package com.takekazex.hypertweak.hook.rules.backgesture.hooks.systemui;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputChannel;
import android.view.InputEventSender;
import android.view.MotionEvent;

import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Standalone app_process test. Only the private channel pair sees these MotionEvents. */
public final class BackInputPumpProbe implements BackInputPump.Client {
    private static final int CENTER_COUNT = 20;
    private static final int STALL_COUNT = 5;
    private static final int COALESCE_COUNT = 12;
    private static final int LATENCY_COUNT = 240;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread producer = new HandlerThread("TestSender");
    private final BackInputPump.EdgeBand edgeBand =
            new BackInputPump.EdgeBand(1200f, 60f, 60f, 80f);

    private final CountDownLatch connected = new CountDownLatch(1);
    private final CountDownLatch stalled = new CountDownLatch(1);
    private final CountDownLatch resumed = new CountDownLatch(1);
    private final CountDownLatch released = new CountDownLatch(1);

    private final long[] sent = new long[CENTER_COUNT + STALL_COUNT + COALESCE_COUNT + LATENCY_COUNT];
    private final long[] latency = new long[LATENCY_COUNT];
    private int replies;
    private volatile int phase;
    private int centerDelivered;
    private int stallDelivered;
    private int coalesceDeliveries;
    private int coalesceSamples;
    private float coalesceLastX;
    private int latencyDelivered;
    private int latencySamples;
    private long worstStallAckNs;
    private int expectedDownId;
    private BackInputPump pump;

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        new BackInputPumpProbe().start();
        Looper.loop();
    }

    private void start() throws Exception {
        InputChannel[] pair = (InputChannel[]) InputChannel.class
                .getMethod("openInputChannelPair", String.class).invoke(null, "HT-private-test");
        producer.start();
        pump = new BackInputPump(pair[1], this);
        Handler send = new Handler(producer.getLooper());
        send.post(() -> {
            InputEventSender sender = new InputEventSender(pair[0], producer.getLooper()) {
                @Override public void onInputEventFinished(int seq, boolean handled) {
                    check(seq == replies++, "out-of-order receipt " + seq);
                    if (seq >= CENTER_COUNT && seq < CENTER_COUNT + STALL_COUNT) {
                        worstStallAckNs = Math.max(worstStallAckNs, System.nanoTime() - sent[seq]);
                    }
                }
            };

            try {
                check(connected.await(2, TimeUnit.SECONDS), "pump never connected");
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }

            // Phase 0: Center-screen gesture must be prefiltered on HT-BackInput (0 main deliveries).
            phase = 0;
            sendGesture(sender, send, 0, CENTER_COUNT, 600f, 2L, 0L);

            // Phase 1: Freeze main for 5.3s, send edge gesture -> immediate ack, stall detected, 0 stale replay.
            send.postDelayed(() -> {
                check(replies == CENTER_COUNT && centerDelivered == 0,
                        "center prefilter failed replies=" + replies + " delivered=" + centerDelivered);
                phase = 1;
                main.post(() -> SystemClock.sleep(5300));
                sendGesture(sender, send, CENTER_COUNT, STALL_COUNT, 12f, 20L, 120L);
            }, 150);

            send.postDelayed(() -> {
                check(stalled.getCount() == 0, "event-driven watchdog failed to withdraw readiness");
                check(replies == CENTER_COUNT + STALL_COUNT, "blocked input during stall: " + replies);
            }, 1000);

            // Phase 2: Coalescing while main is briefly busy (35ms), preserving all historical samples.
            send.postDelayed(() -> {
                check(stallDelivered == 0, "stale replay during stall: " + stallDelivered);
                check(resumed.getCount() == 0, "failed to resume after stall");
                phase = 2;
                main.post(() -> SystemClock.sleep(35));
                sendGesture(sender, send, CENTER_COUNT + STALL_COUNT, COALESCE_COUNT, 10f, 2L, 4L);
            }, 5800);

            // Phase 3: Normal idle interactive latency (4ms spacing).
            send.postDelayed(() -> {
                check(coalesceSamples == COALESCE_COUNT,
                        "coalesced sample loss: " + coalesceSamples + "/" + COALESCE_COUNT);
                check(coalesceDeliveries < COALESCE_COUNT,
                        "moves did not coalesce: " + coalesceDeliveries + "/" + COALESCE_COUNT);
                check(coalesceLastX == 10f + (COALESCE_COUNT - 1),
                        "wrong coalesced tail x: " + coalesceLastX);
                phase = 3;
                sendGesture(sender, send, CENTER_COUNT + STALL_COUNT + COALESCE_COUNT,
                        LATENCY_COUNT, 15f, 4L, 0L);
            }, 6200);

            send.postDelayed(() -> {
                check(replies == sent.length, "missing receipts " + replies + "/" + sent.length);
                check(latencySamples == LATENCY_COUNT,
                        "missing latency samples " + latencySamples + "/" + LATENCY_COUNT);
                sender.dispose();
                pump.close(released::countDown);
                try {
                    check(released.await(2, TimeUnit.SECONDS), "receiver not released");
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
                long[] sampleLatencies = Arrays.copyOf(latency, latencyDelivered);
                Arrays.sort(sampleLatencies);
                long p50 = sampleLatencies[sampleLatencies.length / 2] / 1000;
                long p95 = sampleLatencies[(sampleLatencies.length * 95) / 100] / 1000;
                long max = sampleLatencies[sampleLatencies.length - 1] / 1000;
                System.out.println("PASS receipts=" + replies
                        + " centerDropped=" + CENTER_COUNT
                        + " stale=0 stallAckMaxUs=" + (worstStallAckNs / 1000)
                        + " coalesced=" + coalesceDeliveries + "<-" + coalesceSamples
                        + " delivered=" + latencyDelivered + "/" + latencySamples
                        + " sendToMainUs p50=" + p50 + " p95=" + p95 + " max=" + max);
                System.exit(0);
            }, 7800);
        });
    }

    private void sendGesture(InputEventSender sender, Handler send, int first, int count,
                             float startX, long stepMs, long startDelayMs) {
        long base = SystemClock.uptimeMillis() + startDelayMs;
        for (int i = 0; i < count; i++) {
            int seq = first + i;
            int offset = i;
            int action = i == 0 ? MotionEvent.ACTION_DOWN
                    : i == count - 1 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            send.postAtTime(() -> {
                MotionEvent event = MotionEvent.obtain(
                        base, SystemClock.uptimeMillis(), action, startX + offset, 200f, 0);
                if (action == MotionEvent.ACTION_DOWN && phase == 3) {
                    expectedDownId = id(event);
                }
                sent[seq] = System.nanoTime();
                check(sender.sendInputEvent(seq, event), "send failed");
                event.recycle();
            }, base + i * stepMs);
        }
    }

    private static int id(MotionEvent event) {
        try {
            return (int) MotionEvent.class.getMethod("getId").invoke(event);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    @Override public boolean mayStartGesture(MotionEvent down) {
        return edgeBand.mayBeEdge(down.getRawX());
    }

    @Override public boolean onMotion(MotionEvent event) {
        int count = 1 + event.getHistorySize();
        if (phase == 0) {
            centerDelivered += count;
            return false;
        }
        if (phase == 1) {
            stallDelivered += count;
            return false;
        }
        if (phase == 2) {
            coalesceDeliveries++;
            coalesceSamples += count;
            coalesceLastX = event.getRawX();
            return event.getActionMasked() != MotionEvent.ACTION_UP;
        }
        int seqIndex = Math.round(event.getRawX() - 15f);
        int seq = CENTER_COUNT + STALL_COUNT + COALESCE_COUNT + seqIndex;
        latency[latencyDelivered++] = System.nanoTime() - sent[seq];
        latencySamples += count;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            check(id(event) == expectedDownId, "lost DOWN id");
        }
        return event.getActionMasked() != MotionEvent.ACTION_UP;
    }

    @Override public void onConnected() { connected.countDown(); }
    @Override public void onStalled() { stalled.countDown(); }
    @Override public void onResumed() { resumed.countDown(); }
    @Override public void onFailure(Throwable error) { throw new AssertionError(error); }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
