#include "nexview_ui.h"
#include "slint_render_test_platform.h"

#include <iostream>
#include <fstream>
#include "ui/ui_localization.h"
#include "../src/gui/assets/fonts/fa_solid_900.h"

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
  screen.Click(813, 233);
  if (!Check(watch == 1 && control == 0 && main->get_start_view_only(),
             "Watch must open a view-only connection")) return false;
  screen.Click(650, 233);
  return Check(watch == 1 && control == 1 && !main->get_start_view_only(),
               "Normal connect must reset the view-only option");
}

// Capture the native component with synthetic data only, never a user's window.
bool VerifyWorkbench(RenderTestPlatform& platform, bool roomy, bool lan, bool capture) {
  auto main = nexview::ui::MainWindow::create();
  auto& screen = *platform.adapter;
  main->window().window_handle().register_font_from_data(fa_solid_900_ttf, fa_solid_900_ttf_len);
  nexview::ui_localization::ApplyMainWindowStrings(main, 0);
  main->set_roomy_workbench(roomy);
  main->global<nexview::ui::Appearance>().set_daylight(true);
  main->set_appearance_index(1);
  main->set_current_version("1.1.1");
  main->set_lan_mode(lan);
  main->set_lan_listening(true);
  auto addresses = std::make_shared<slint::VectorModel<slint::SharedString>>();
  addresses->push_back("192.0.2.14");
  main->set_lan_interfaces(addresses);
  main->set_lan_interface_draft_index(0);
  main->set_local_id("381 642 905");
  main->set_local_password("sample");
  main->set_lan_new_password("sample");
  main->set_signal_connected(true);
  main->set_self_hosted_enabled(true);
  main->set_host_presence(nexview::ui::HostPresence::Online);
  main->set_trusted_devices_only(true);
  auto rows = std::make_shared<slint::VectorModel<nexview::ui::RecentConnection>>();
  for (int i = 0; i < 2; ++i) {
    nexview::ui::RecentConnection row{};
    row.remote_id = i ? "859 630 248" : "216 830 475";
    row.display_name = i ? "客厅主机" : "工作笔记本";
    row.platform = "windows";
    row.online = i == 0;
    rows->push_back(row);
  }
  if (!lan) main->set_recent_connections(rows);
  main->window().set_size(slint::LogicalSize({main->get_minimum_window_width(),
                                               main->get_minimum_window_height()}));
  main->show();
  screen.Settle();
  if (capture) {
    std::ofstream pixels(std::string("workbench-") + (roomy ? "wide" : "compact") +
                         (lan ? "-ip.rgb" : "-id.rgb"), std::ios::binary);
    pixels.write(reinterpret_cast<const char*>(screen.pixels.data()), screen.pixels.size() * 3);
    if (!pixels) return false;
  }
  int bright = 0;
  const int left = roomy ? 248 : 228;
  const int top = roomy ? 98 : 66;
  for (int x = 20; x < 280; x += 2)
    for (int y = 90; y < 195; y += 2)
      if (screen.Light(left + x, top + y)) ++bright;
  if (!Check(bright < 1200,
             "The identity panel should have a dark background")) return false;
  if (!Check(!main->get_password_visible(), "Access password must start masked")) return false;
  if (!lan) {
    int watch = 0;
    main->set_remote_id_input("123 456 789");
    main->on_watch_requested([&](auto){ ++watch; });
    screen.Click(roomy ? 1040 : 813, roomy ? 265 : 233);
    if (!Check(watch == 1, "Watch button is not reachable")) return false;
  }
  return true;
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

int main(int argc, char** argv) {
  auto platform = std::make_unique<RenderTestPlatform>();
  auto* backend = platform.get();
  slint::platform::set_platform(std::move(platform));
  for (bool roomy : {false, true}) {
    for (bool lan : {false, true}) {
      if (!VerifyWorkbench(*backend, roomy, lan, argc == 2 && std::string(argv[1]) == "--capture")) return 1;
    }
  }
  if (!VerifyTrustSetting(*backend)) return 1;
  if (!VerifyAppearance(*backend)) return 1;
  if (!VerifyWatch(*backend)) return 1;
  std::cout << "Slint trust toggle and appearance passed.\n";
}
