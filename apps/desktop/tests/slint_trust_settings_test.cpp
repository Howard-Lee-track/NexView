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
  // Compact page inset (28) + right margin (16) + half a switch (19).
  constexpr int x = 837;
  main->window().set_size(slint::LogicalSize({width, height}));
  main->show();
  main->set_trusted_devices_open(true);
  screen.Settle();
  const auto off = screen.pixels;
  main->set_trusted_devices_only(true);
  screen.Settle();
  int first = -1, last = -1;
  for (int y = 100; y < 122; ++y) {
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
  main->set_current_version("1.1.2");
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
  auto active = std::make_shared<slint::VectorModel<nexview::ui::ControllerEntry>>();
  nexview::ui::ControllerEntry guest{};
  guest.remote_id = "216830475";
  guest.display_name = "办公平板";
  active->push_back(guest);
  main->set_controllers(active);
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
  auto snapshot = [&](std::string name) {
    screen.Settle();
    if (!capture) return;
    std::ofstream out(name + (roomy ? "-wide.rgb" : "-compact.rgb"), std::ios::binary);
    out.write(reinterpret_cast<const char*>(screen.pixels.data()), screen.pixels.size() * 3);
  };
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
  if (lan) {
    screen.Click(roomy ? 728 : 598, roomy ? 195 : 162);
    screen.Key("1"); screen.Key("9"); screen.Key("2"); screen.Key(".");
    screen.Key("0"); screen.Key("."); screen.Key("2"); screen.Key(".");
    screen.Key("8"); screen.Key(":"); screen.Key("4"); screen.Key("2");
    snapshot("endpoint");
    if (!Check(main->get_remote_id_input() == "192.0.2.8:42", "IPv4 and port input failed")) {
      std::cerr << "Actual endpoint: " << main->get_remote_id_input().data() << "\n";
      return false;
    }
    main->invoke_reset_remote_id();
    screen.Settle();
    screen.Key("desk.example:5488");
    if (!Check(main->get_remote_id_input() == "desk.example:5488", "Domain paste failed")) return false;
    main->invoke_reset_remote_id();
    screen.Settle();
    screen.Click(roomy ? 728 : 598, roomy ? 195 : 162);
    screen.Key("[2001:db8::1]:52888");
    if (!Check(main->get_remote_id_input() == "[2001:db8::1]:52888", "IPv6 paste failed")) return false;
  } else {
    auto history = std::make_shared<slint::VectorModel<nexview::ui::IncomingControllerRecord>>();
    nexview::ui::IncomingControllerRecord guest_row{};
    guest_row.remote_id = "216 830 475";
    guest_row.display_name = "办公平板";
    guest_row.last_connected = "2026-12-12 18:03";
    guest_row.connected = true;
    history->push_back(guest_row);
    main->set_incoming_history(history);
    main->set_show_incoming_history(true);
    snapshot("history");
    auto notes = std::make_shared<slint::VectorModel<slint::SharedString>>();
    notes->push_back("调整工作台状态栏和来访记录间距。点击铃铛即可查看本版本更新日志。");
    notes->push_back("IP 连接支持分段填写地址和端口，也可粘贴完整地址或输入域名。");
    notes->push_back("本机配对信息、添加设备与可信设备名单分区显示。点击复制图标可分别复制设备 ID 和指纹。");
    notes->push_back("设置开关即时保存。放大设置文字，减淡远控期间不可用的控件。");
    main->set_installed_release_notes(notes);
    screen.Click(roomy ? 1046 : 820, roomy ? 53 : 34);
    if (!Check(main->get_messages_open(), "Bell must open installed release notes")) return false;
    snapshot("notes");
    screen.Key(slint::platform::key_codes::Escape);
    if (!Check(!main->get_messages_open(), "Escape must close release notes")) return false;
    auto trusted = std::make_shared<slint::VectorModel<nexview::ui::TrustedDeviceEntry>>();
    nexview::ui::TrustedDeviceEntry tablet{};
    tablet.display_name = "办公平板"; tablet.device_id = "216 830 475";
    trusted->push_back(tablet);
    main->set_trusted_devices(trusted);
    main->set_device_fingerprint("a1234567 b2345678 c3456789 d4567890 e5678901 f6789012 01234567 12345678");
    main->set_trusted_devices_open(true);
    snapshot("trust");
    std::string copied;
    main->on_trust_action([&](slint::SharedString action, auto, auto) { copied = action.data(); });
    screen.Click(roomy ? 634 : 495, roomy ? 274 : 264);
    if (!Check(copied == "copy-id", "ID icon should copy only the device ID")) return false;
    screen.Click(roomy ? 634 : 495, roomy ? 318 : 308);
    if (!Check(copied == "copy-fingerprint", "Fingerprint icon should copy only the fingerprint")) return false;
    main->set_trusted_devices_open(false);
    main->set_settings_session_active(true);
    main->set_settings_open(true);
    main->set_ip_direct_enabled_draft(true);
    main->set_lan_listen_all_draft(true);
    main->set_privacy_setting_available(true);
    main->set_lock_on_disconnect_available(true);
    main->set_language_index(0);
    main->set_language_options(std::make_shared<slint::VectorModel<slint::SharedString>>(
        std::vector<slint::SharedString>{"简体中文", "English"}));
    for (int tab : {0, 1, 2, 3, 4}) {
      main->set_settings_subtab(tab);
      snapshot("settings-" + std::to_string(tab));
    }
    main->set_settings_subtab(0);
    main->set_self_host_settings_open(true);
    main->set_server_host("signal.example.com");
    main->set_server_port("8443");
    snapshot("settings-server");
    main->set_self_host_settings_open(false);
    main->global<nexview::ui::Appearance>().set_daylight(false);
    snapshot("settings-night");
    int commits = 0, batch_saves = 0;
    using Switch = nexview::ui::SettingSwitch;
    auto last = Switch::SelfHost;
    main->on_save_settings([&] { ++batch_saves; return true; });
    main->on_save_switch([&](Switch key, bool desired) {
      ++commits;
      last = key;
      return commits == 2 ? !desired : desired;
    });
    const int sx = roomy ? 1054 : 836;
    const int sy = roomy ? 195 : 185;
    screen.Click(sx, sy);
    if (!Check(commits == 0, "An active session must block server changes")) return false;
    screen.Click(sx, sy + 92);
    if (!Check(commits == 1 && last == Switch::ListenAll && !main->get_lan_listen_all_draft(),
               "A listener switch should commit once on click")) return false;
    screen.Click(sx, sy + 92);
    if (!Check(commits == 2 && !main->get_lan_listen_all_draft(),
               "Failed commits must restore the last state")) return false;
    main->set_settings_subtab(2);
    screen.Settle();
    screen.Click(sx, sy + 46);
    if (!Check(commits == 3 && last == Switch::RateControl && batch_saves == 0 &&
               main->get_server_host() == "signal.example.com",
               "A switch with a hint must not save another editor")) return false;
    main->set_settings_subtab(0);
    main->set_settings_session_active(false);
    main->global<nexview::ui::Appearance>().set_daylight(true);
    main->set_file_save_path("Downloads");
    snapshot("settings-draft");
    screen.Click(roomy ? 1045 : 828, roomy ? 51 : 41);
    if (!Check(batch_saves == 1 && commits == 3, "Draft Save must remain available")) return false;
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
