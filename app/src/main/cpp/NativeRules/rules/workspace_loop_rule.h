// SPDX-License-Identifier: Apache-2.0
#pragma once

namespace hypertweak::native {

void SetWorkspaceLoopEnabled(bool enabled);
bool WorkspaceLoopRequested();
// True while the request still needs its targets scanned on the worker.
bool WorkspaceLoopNeedsPreparation();
// Worker only: scans and caches the targets for this Dart image.
bool PrepareWorkspaceLoopTargets(void* handle);
// Apply boundaries: consumes prepared targets, installs the passive shim once
// and publishes readiness. Disabling only clears readiness.
bool ApplyWorkspaceLoopRule(void* handle);
const char* WorkspaceLoopRuleReason();
void ResetWorkspaceLoopAfterFork();

}  // namespace hypertweak::native
