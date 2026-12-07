// SPDX-License-Identifier: Apache-2.0
#pragma once
namespace hypertweak::native {
void SetWidgetClockEnabled(bool enabled);
bool WidgetClockNeedsPreparation(void* handle);
bool PrepareWidgetClock(void* handle, bool wanted);
void ReplayWidgetClock();
int TakeWidgetClock();
}
