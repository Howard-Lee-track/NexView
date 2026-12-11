#ifndef _RENDER_H_
#define _RENDER_H_

#include <memory>

namespace nexview {

class GuiApplication;

// Stable application-facing facade. The Slint application and feature
// controllers remain private implementation details.
class Render {
public:
  Render();
  ~Render();

  Render(const Render &) = delete;
  Render &operator=(const Render &) = delete;

  int Run(bool login_launch = false);
#ifdef _WIN32
  int RunUnattended(void* stop_event, void* heartbeat);
#endif

private:
  std::unique_ptr<GuiApplication> application_;
};

} // namespace nexview

#endif
