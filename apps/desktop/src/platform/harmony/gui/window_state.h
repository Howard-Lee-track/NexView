#ifndef _WINDOW_STATE_H_
#define _WINDOW_STATE_H_

namespace slint { class Window; }
namespace nexview {
// GUI-thread query of the native window focus delivered by Harmony ArkUI.
bool IsHarmonyWindowActive(const slint::Window& window);
}

#endif
