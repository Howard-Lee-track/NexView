#ifndef _HEADLESS_SESSION_H_
#define _HEADLESS_SESSION_H_

#include <functional>

namespace nexview {

// Must run before logging, SDL, Slint or any worker threads are initialized.
// Automatically selects the user's existing desktop, or supervises a private Xvfb
// server and the application as children for the duration of a headless session.
int RunWithLinuxDisplay(int argc, char* argv[],
                        const std::function<int()>& run_application,
                        const std::function<bool()>& prepare_headless = {});

}  // namespace nexview

#endif