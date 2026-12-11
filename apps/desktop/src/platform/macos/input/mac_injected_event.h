#ifndef _MAC_INJECTED_EVENT_H_
#define _MAC_INJECTED_EVENT_H_

#include <cstdint>

namespace nexview {
// Shared by the keyboard/mouse injectors and the privacy input tap.
inline constexpr int64_t kNexViewInjectedEvent = 0x4e45585649455700;
}

#endif