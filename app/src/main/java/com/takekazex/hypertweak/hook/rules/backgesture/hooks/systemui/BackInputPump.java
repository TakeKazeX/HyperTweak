package com.takekazex.hypertweak.hook.rules.backgesture.hooks.systemui;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.InputChannel;
import android.view.InputEvent;
import android.view.InputEventReceiver;
import android.view.MotionEvent;

/**
 * Decouples the spy {@link InputEventReceiver} from SystemUI's main thread so
 * {@code finishInputEvent} always completes promptly even while main is blocked.
 *
 * <p>Uses zero idle timers: stall detection arms only when work is queued to main,
 * non-edge streams can be rejected on the input thread before copying, and consecutive
 * {@link MotionEvent#ACTION_MOVE} samples coalesce via {@link MotionEvent#addBatch} while
 * preserving full touch history for {@code VelocityTracker}.
 */
final class BackInputPump {
    interface Client {
        /** Fast input-thread prefilter for ACTION_DOWN; return false to drop without copying. */
        default boolean mayStartGesture(MotionEvent down) {
            return true;
        }
        void onConnected();
        void onFailure(Throwable error);
        boolean onMotion(MotionEvent event);
        void onStalled();
        void onResumed();
    }

    /** Immutable conservative edge prefilter snapshot shared from main to the input thread. */
    static final class EdgeBand {
        final float leftLimit;
        final float rightStart;

        EdgeBand(float displayWidth, float leftTouchWidth, float rightTouchWidth, float safetyMarginPx) {
            float margin = Math.max(0.0f, safetyMarginPx);
            this.leftLimit = Math.max(0.0f, leftTouchWidth) + margin;
            this.rightStart = Math.max(0.0f, displayWidth - (Math.max(0.0f, rightTouchWidth) + margin));
        }

        boolean mayBeEdge(float rawX) {
            return leftLimit >= rightStart || rawX < leftLimit || rawX >= rightStart;
        }
    }

    /** Pure input-thread stall watchdog state machine (unit-tested on JVM). */
    static final class StallWatchdog {
        static final long OUTCOME_IDLE = 0L;
        static final long OUTCOME_STALLED = -1L;

        private final long stallMs;
        private final long minRecheckMs;
        private boolean armed;
        private long checkTargetSeq;
        private long lastEnqueuedMs;

        StallWatchdog(long stallMs, long minRecheckMs) {
            this.stallMs = stallMs;
            this.minRecheckMs = minRecheckMs;
        }

        /** Returns the delay to schedule on the input Handler, or 0 if already armed. */
        long onEnqueued(long seq, long nowMs) {
            lastEnqueuedMs = nowMs;
            if (armed) return 0L;
            armed = true;
            checkTargetSeq = seq;
            return stallMs;
        }

        void reset() {
            armed = false;
            checkTargetSeq = 0L;
            lastEnqueuedMs = 0L;
        }

        /**
         * Evaluates the timer callback.
         *
         * @return {@link #OUTCOME_IDLE} when main caught up, {@link #OUTCOME_STALLED} when main
         * is externally stalled, or a positive delay in milliseconds to re-arm.
         */
        long onTimer(long nowMs, long sentSeq, long mainEnteredSeq, boolean inClientCallback) {
            armed = false;
            if (mainEnteredSeq >= sentSeq) {
                return OUTCOME_IDLE;
            }
            if (mainEnteredSeq >= checkTargetSeq) {
                // Main made forward progress since checkTargetSeq was queued.
                checkTargetSeq = sentSeq;
                long elapsed = Math.max(0L, nowMs - lastEnqueuedMs);
                long delay = Math.max(minRecheckMs, stallMs - elapsed);
                armed = true;
                return delay;
            }
            if (inClientCallback) {
                // Main is actively running our own gesture callback; do not self-cancel.
                armed = true;
                return stallMs;
            }
            return OUTCOME_STALLED;
        }
    }

    static final long DEFAULT_STALL_MS = 350L;
    private static final long MIN_RECHECK_MS = 50L;
    private static final int INITIAL_QUEUE_CAPACITY = 8;

    private final HandlerThread thread =
            new HandlerThread("HT-BackInput", Process.THREAD_PRIORITY_URGENT_DISPLAY);
    private final Handler main = Handler.createAsync(Looper.getMainLooper());
    private final Client client;
    private final Handler input;
    private final StallWatchdog watchdog;

    private final Object queueLock = new Object();
    private MotionEvent[] qEvents = new MotionEvent[INITIAL_QUEUE_CAPACITY];
    private int[] qStreams = new int[INITIAL_QUEUE_CAPACITY];
    private long[] qSeqs = new long[INITIAL_QUEUE_CAPACITY];
    private int qHead;
    private int qSize;
    private boolean drainScheduled;
    private long sentSeq;

    private InputEventReceiver receiver;
    private volatile boolean closed;
    private volatile boolean connected;
    private volatile boolean stalled;
    // Written only by the input thread (monotonically increasing); read by main.
    private volatile int stalledThroughStream;
    // Written only by the main thread; read by input and main.
    private volatile int mainRejectedStream;
    // Written only by the main thread; read by the input thread's watchdog.
    private volatile long mainEnteredSeq;
    private volatile boolean inClientCallback;

    // Input-thread-only stream tracking.
    private int stream;
    private int inputRejectedStream;
    private boolean forwardedToMain;

    private final Runnable drainTask = this::drainMain;
    private final Runnable watchdogTask = this::checkStall;
    private final Runnable resumeTask = this::resumeOnMain;

    BackInputPump(InputChannel channel, Client client) {
        this(channel, client, DEFAULT_STALL_MS);
    }

    BackInputPump(InputChannel channel, Client client, long stallMs) {
        this.client = client;
        this.watchdog = new StallWatchdog(Math.max(50L, stallMs), Math.min(MIN_RECHECK_MS, Math.max(10L, stallMs / 4L)));
        thread.start();
        input = new Handler(thread.getLooper());
        input.post(() -> connect(channel));
    }

    Handler inputHandler() {
        return input;
    }

    private void connect(InputChannel channel) {
        if (closed) return;
        try {
            receiver = new InputEventReceiver(channel, input.getLooper()) {
                @Override public void onInputEvent(InputEvent event) {
                    try {
                        if (!closed && connected && !stalled && event instanceof MotionEvent motion) {
                            handleInputOnThread(motion);
                        }
                    } finally {
                        // Ownership is taken via pilferPointers, independently of this spy receipt.
                        finishInputEvent(event, false);
                    }
                }
            };
        } catch (Throwable failure) {
            main.post(() -> client.onFailure(failure));
            return;
        }
        main.post(() -> {
            if (closed) return;
            connected = true;
            client.onConnected();
        });
    }

    private void handleInputOnThread(MotionEvent motion) {
        int action = motion.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (forwardedToMain && stream == mainRejectedStream) {
                forwardedToMain = false;
            }
            stream++;
            if (!forwardedToMain && !client.mayStartGesture(motion)) {
                inputRejectedStream = stream;
                return;
            }
            forwardedToMain = true;
        } else {
            if (stream <= stalledThroughStream
                    || stream == inputRejectedStream
                    || stream == mainRejectedStream) {
                if (stream == mainRejectedStream) {
                    forwardedToMain = false;
                }
                return;
            }
        }
        long enqueuedSeq = enqueueToMain(stream, motion, action);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            forwardedToMain = false;
        }
        if (enqueuedSeq > 0L) {
            long delay = watchdog.onEnqueued(enqueuedSeq, SystemClock.uptimeMillis());
            if (delay > 0L) {
                input.postDelayed(watchdogTask, delay);
            }
        }
    }

    /**
     * Enqueues a copy for main or coalesces into a pending tail {@code ACTION_MOVE}.
     *
     * @return the new sequence number if a new slot was appended, or {@code 0} if coalesced/dropped.
     */
    private long enqueueToMain(int eventStream, MotionEvent motion, int action) {
        synchronized (queueLock) {
            if (closed || stalled) return 0L;
            if (action == MotionEvent.ACTION_MOVE && qSize > 0) {
                int tailIdx = (qHead + qSize - 1) & (qEvents.length - 1);
                if (qStreams[tailIdx] == eventStream) {
                    MotionEvent tail = qEvents[tailIdx];
                    if (tail.getActionMasked() == MotionEvent.ACTION_MOVE
                            && tryCoalesceMove(tail, motion)) {
                        return 0L;
                    }
                }
            }
            MotionEvent copy = MotionEvent.obtain(motion);
            if (qSize == qEvents.length) growQueueLocked();
            int idx = (qHead + qSize) & (qEvents.length - 1);
            long seq = ++sentSeq;
            qEvents[idx] = copy;
            qStreams[idx] = eventStream;
            qSeqs[idx] = seq;
            qSize++;
            if (!drainScheduled) {
                drainScheduled = true;
                main.post(drainTask);
            }
            return seq;
        }
    }

    private void growQueueLocked() {
        int oldCap = qEvents.length;
        int newCap = oldCap << 1;
        MotionEvent[] nextEvents = new MotionEvent[newCap];
        int[] nextStreams = new int[newCap];
        long[] nextSeqs = new long[newCap];
        int firstPart = oldCap - qHead;
        System.arraycopy(qEvents, qHead, nextEvents, 0, firstPart);
        System.arraycopy(qStreams, qHead, nextStreams, 0, firstPart);
        System.arraycopy(qSeqs, qHead, nextSeqs, 0, firstPart);
        if (qHead > 0) {
            System.arraycopy(qEvents, 0, nextEvents, firstPart, qHead);
            System.arraycopy(qStreams, 0, nextStreams, firstPart, qHead);
            System.arraycopy(qSeqs, 0, nextSeqs, firstPart, qHead);
        }
        qEvents = nextEvents;
        qStreams = nextStreams;
        qSeqs = nextSeqs;
        qHead = 0;
    }

    private void clearQueueLocked() {
        int mask = qEvents.length - 1;
        for (int i = 0; i < qSize; i++) {
            int idx = (qHead + i) & mask;
            MotionEvent event = qEvents[idx];
            qEvents[idx] = null;
            if (event != null) event.recycle();
        }
        qHead = 0;
        qSize = 0;
    }

    private static boolean tryCoalesceMove(MotionEvent target, MotionEvent incoming) {
        if (target.getPointerCount() != 1 || incoming.getPointerCount() != 1
                || target.getPointerId(0) != incoming.getPointerId(0)
                || target.getDeviceId() != incoming.getDeviceId()
                || target.getSource() != incoming.getSource()) {
            return false;
        }
        // Only merge via 1-pointer addBatch when local and raw coordinates match (identity transform).
        if (target.getX() != target.getRawX() || target.getY() != target.getRawY()
                || incoming.getX() != incoming.getRawX() || incoming.getY() != incoming.getRawY()) {
            return false;
        }
        int meta = incoming.getMetaState();
        int history = incoming.getHistorySize();
        for (int i = 0; i < history; i++) {
            target.addBatch(incoming.getHistoricalEventTime(i),
                    incoming.getHistoricalX(i), incoming.getHistoricalY(i),
                    incoming.getHistoricalPressure(i), incoming.getHistoricalSize(i),
                    meta);
        }
        target.addBatch(incoming.getEventTime(),
                incoming.getX(), incoming.getY(),
                incoming.getPressure(), incoming.getSize(),
                meta);
        return true;
    }

    private void drainMain() {
        while (true) {
            final MotionEvent event;
            final int eventStream;
            final long eventSeq;
            synchronized (queueLock) {
                if (qSize == 0) {
                    drainScheduled = false;
                    return;
                }
                event = qEvents[qHead];
                eventStream = qStreams[qHead];
                eventSeq = qSeqs[qHead];
                qEvents[qHead] = null;
                qHead = (qHead + 1) & (qEvents.length - 1);
                qSize--;
            }
            mainEnteredSeq = eventSeq;
            try {
                if (!closed && !stalled
                        && eventStream > stalledThroughStream
                        && eventStream != mainRejectedStream) {
                    inClientCallback = true;
                    try {
                        if (!client.onMotion(event)) {
                            mainRejectedStream = eventStream;
                        }
                    } finally {
                        inClientCallback = false;
                    }
                }
            } finally {
                event.recycle();
            }
        }
    }

    private void checkStall() {
        if (closed || stalled) {
            watchdog.reset();
            return;
        }
        long currentSentSeq;
        synchronized (queueLock) {
            currentSentSeq = sentSeq;
        }
        long outcome = watchdog.onTimer(
                SystemClock.uptimeMillis(), currentSentSeq, mainEnteredSeq, inClientCallback);
        if (outcome == StallWatchdog.OUTCOME_IDLE) {
            return;
        }
        if (outcome > 0L) {
            input.postDelayed(watchdogTask, outcome);
            return;
        }
        // Main failed to enter checkTargetSeq for >= stallMs while outside our callback.
        synchronized (queueLock) {
            stalledThroughStream = stream;
            stalled = true;
            clearQueueLocked();
        }
        forwardedToMain = false;
        client.onStalled();
        // Fence runs on main after any in-flight drainMain, clearing stalled once main is responsive.
        main.post(resumeTask);
    }

    private void resumeOnMain() {
        if (closed) return;
        stalled = false;
        client.onResumed();
    }

    boolean isStalled() {
        return stalled;
    }

    void close(Runnable release) {
        closed = true;
        synchronized (queueLock) {
            clearQueueLocked();
        }
        input.post(() -> {
            input.removeCallbacks(watchdogTask);
            watchdog.reset();
            try {
                if (receiver != null) receiver.dispose();
            } catch (Throwable failure) {
                main.post(() -> client.onFailure(failure));
            } finally {
                thread.quit();
                release.run();
            }
        });
    }
}
