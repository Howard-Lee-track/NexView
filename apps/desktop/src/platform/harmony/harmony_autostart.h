#ifndef _HARMONY_AUTOSTART_H_
#define _HARMONY_AUTOSTART_H_

namespace nexview {
enum class HarmonyAutostartStatus { checking, enabled, disabled, unsupported, failed };

// ArkTS publishes system state; the GUI reads it without waiting on a service.
HarmonyAutostartStatus GetHarmonyAutostartStatus();
void SetHarmonyAutostartStatus(HarmonyAutostartStatus status);
void RefreshHarmonyAutostartStatus();
}

#endif
