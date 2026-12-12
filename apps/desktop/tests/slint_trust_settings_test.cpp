#include "nexview_ui.h"
#include "slint_render_test_platform.h"

#include <iostream>

namespace {
bool Check(bool value, const char* message) {
  if (!value) std::cerr << message << '\n';
  return value;
}

bool VerifyTrustSetting(RenderTestPlatform& platform) {
  auto main = nexview::ui::MainWindow::create();
  auto& screen = *platform.adapter;
  constexpr float width = 900, height = 560;
  // Hero ToggleSwitch inside the embedded TrustedDevicesPanel:
  // sidebar (204) + inset (24) + panel width (648) - right margin (16) - switch half (19) = 841.
  constexpr int x = 841;
  main->window().set_size(slint::LogicalSize({width, height}));
  main->show();
  main->set_trusted_devices_open(true);
  screen.Settle();
  const auto off = screen.pixels;
  main->set_trusted_devices_only(true);
  screen.Settle();
  int first = -1, last = -1;
  for (int y = 78; y < 101; ++y) {
    const auto now = screen.pixels.at(y * screen.extent.width + x);
    const auto before = off.at(y * screen.extent.width + x);
    if (now.r == before.r && now.g == before.g && now.b == before.b) continue;
    if (first < 0) first = y;
    last = y;
  }
  if (!Check(first >= 0 && last - first <= 22, "The trust switch must be visible")) return false;
  const int y = (first + last) / 2;
  int changes = 0;
  main->on_trust_action([&](slint::SharedString action, auto, auto) {
    if (action != "toggle-only") return;
    ++changes;
    main->set_trusted_devices_only(!main->get_trusted_devices_only());
    main->set_trust_setting_pending(true);
  });
  screen.Click(x, y);
  if (!Check(changes == 1 && !main->get_trusted_devices_only(),
             "Turning off trusted-only access must commit directly from the switch")) return false;
  screen.Click(x, y);
  if (!Check(changes == 1, "A pending host update must block duplicate toggle actions")) return false;
  main->set_trust_setting_pending(false);
  screen.Settle();
  screen.Click(x, y);
  return Check(changes == 2 && main->get_trusted_devices_only(),
               "The trust switch must also enable directly after the host confirms");
}

bool VerifyWatch(RenderTestPlatform& platform) {
  auto main = nexview::ui::MainWindow::create();
  main->window().set_size(slint::LogicalSize({900, 560}));
  main->set_remote_id_input("123 456 789");
  int watch = 0, control = 0;
  main->on_watch_requested([&](slint::SharedString id) {
    if (id == "123 456 789") ++watch;
  });
  main->on_connect_requested([&](slint::SharedString id) {
    if (id == "123 456 789") ++control;
  });
  main->show();
  auto& screen = *platform.adapter;
  screen.Settle();
  screen.Click(813, 242);
  if (!Check(watch == 1 && control == 0 && main->get_start_view_only(),
             "Watch must open a view-only connection")) return false;
  screen.Click(650, 242);
  return Check(watch == 1 && control == 1 && !main->get_start_view_only(),
               "Normal connect must reset the view-only option");
}

bool VerifyAppearance(RenderTestPlatform& platform) {
  auto main = nexview::ui::MainWindow::create();
  main->window().set_size(slint::LogicalSize({900, 560}));
  main->show();
  auto& screen = *platform.adapter;
  screen.Settle();
  const auto night = screen.Region(8, 40, 32, 48);
  int changes = 0;
  main->on_appearance_changed([&](bool daylight) {
    ++changes;
    main->global<nexview::ui::Appearance>().set_daylight(daylight);
  });
  main->set_appearance_index(1);
  screen.Settle();
  if (!Check(changes == 1 && main->global<nexview::ui::Appearance>().get_daylight(),
             "Selecting daylight must update the theme once")) return false;
  if (!Check(screen.Region(8, 40, 32, 48) != night,
             "The daylight theme must repaint the workbench")) return false;
  main->set_appearance_index(0);
  screen.Settle();
  return Check(changes == 2 && screen.Region(8, 40, 32, 48) == night,
               "Selecting night must restore the original palette");
}

}  // namespace

int main() {
  auto platform = std::make_unique<RenderTestPlatform>();
  auto* backend = platform.get();
  slint::platform::set_platform(std::move(platform));
  if (!VerifyTrustSetting(*backend)) return 1;
  if (!VerifyAppearance(*backend)) return 1;
  if (!VerifyWatch(*backend)) return 1;
  std::cout << "Slint trust toggle and appearance passed.\n";
}
