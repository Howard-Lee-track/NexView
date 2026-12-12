#ifdef _WIN32
#ifdef NEXVIEW_DEBUG
#pragma comment(linker, "/subsystem:\"console\"")
#else
#pragma comment(linker, "/subsystem:\"windows\" /entry:\"mainCRTStartup\"")
#endif
#endif

#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <iostream>
#include <memory>
#include <string>

#ifdef _WIN32
#include <cstdio>
#include <nlohmann/json.hpp>

#include "platform/windows/autostart_task.h"
#include "platform/windows/executable_path.h"
#include "platform/windows/gui/slint_backend.h"
#include "platform/windows/runtime_daemon.h"
#include "platform/windows/service/autostart_control.h"
#include "service_host.h"
#include "service_lifetime.h"
#include "shutdown_order.h"
#include "unattended_config.h"
#include "shared_identity.h"
#endif

#include "config_center.h"
#include "path_manager.h"
#include "platform/autostart_backend.h"
#include "platform/instance_activation.h"
#include "platform/single_instance.h"
#include "rd_log.h"
#include "render.h"
#if NEXVIEW_HAS_UPDATER
#include "updater/update_platform.h"
#endif

#ifdef __linux__
#include "SimpleIni.h"
#include "platform/linux/headless/headless_console.h"
#include "platform/linux/headless/headless_session.h"
#include "platform/linux/privacy/privacy_guard.h"
#include "platform/linux/runtime_daemon.h"
#endif

#ifdef __APPLE__
#include "platform/macos/runtime_daemon.h"
#endif

#ifdef _WIN32
namespace {

void EnsureConsoleForCli() {
  static bool console_ready = false;
  if (console_ready) {
    return;
  }

  if (!AttachConsole(ATTACH_PARENT_PROCESS)) {
    DWORD error = GetLastError();
    if (error != ERROR_ACCESS_DENIED) {
      AllocConsole();
    }
  }

  FILE* stream = nullptr;
  freopen_s(&stream, "CONOUT$", "w", stdout);
  freopen_s(&stream, "CONOUT$", "w", stderr);
  freopen_s(&stream, "CONIN$", "r", stdin);
  SetConsoleOutputCP(CP_UTF8);
  console_ready = true;
}

void PrintServiceCliUsage() {
  std::cout
      << "NexView service management commands\n"
      << "  --service-install    Install the sibling NexViewService.exe\n"
      << "  --service-repair     Update the service path and restart it\n"
      << "  --service-uninstall  Remove the installed Windows service\n"
      << "  --service-start      Start the Windows service\n"
      << "  --service-stop       Stop the Windows service\n"
      << "  --service-sas        Ask the service to send Secure Attention "
         "Sequence\n"
      << "  --service-ping       Ping the service over named pipe IPC\n"
      << "  --service-check      Check unattended service, host version and signaling\n"
      << "  --service-status     Query service runtime status\n"
      << "  --service-help       Show this help\n";
  std::cout
      << "  --unattended-enable  Enable the shared device identity before login\n"
      << "  --unattended-disable Stop the machine host and disable boot "
         "startup\n"
      << "  --unattended-status  Show machine host status and connection "
         "credentials\n";
}

std::filesystem::path GetSiblingServiceExecutablePath() {
  return nexview::platform::SiblingExecutablePath(L"NexViewService.exe");
}

bool IsServiceCliCommand(const char* arg) {
  if (arg == nullptr) {
    return false;
  }

  return std::strcmp(arg, "--service-install") == 0 ||
         std::strcmp(arg, "--service-repair") == 0 ||
         std::strcmp(arg, "--unattended-enable") == 0 ||
         std::strcmp(arg, "--unattended-disable") == 0 ||
         std::strcmp(arg, "--unattended-status") == 0 ||
         std::strcmp(arg, "--purge-unattended-profile") == 0 ||
         std::strcmp(arg, "--service-uninstall") == 0 ||
         std::strcmp(arg, "--service-start") == 0 ||
         std::strcmp(arg, "--service-stop") == 0 ||
         std::strcmp(arg, "--service-sas") == 0 ||
         std::strcmp(arg, "--service-ping") == 0 ||
         std::strcmp(arg, "--service-check") == 0 ||
         std::strcmp(arg, "--service-status") == 0 ||
         std::strcmp(arg, "--service-help") == 0;
}

void TryStartManagedWindowsService() {
  std::filesystem::path service_path = GetSiblingServiceExecutablePath();
  if (service_path.empty() || !std::filesystem::exists(service_path)) {
    return;
  }

  if (!nexview::IsNexViewServiceInstalled()) {
    return;
  }

  if (nexview::IsUnattendedEnabled() && !nexview::IsSharedIdentityServiceConfigured()) {
    if (!nexview::RepairNexViewService(service_path.wstring()))
      nexview::get_logger()->warn("Could not prepare the service for shared-identity migration");
    return;
  }
  nexview::StartNexViewService();
}

int HandleServiceCliCommand(const std::string& command) {
  EnsureConsoleForCli();

  if (command == "--service-help") {
    PrintServiceCliUsage();
    return 0;
  }

  if (command.rfind("--unattended-", 0) == 0) {
    if (!nexview::IsAdministratorProcess()) {
      std::cerr << "Run this command from an administrator terminal.\n";
      return 1;
    }
    if (command == "--unattended-status") {
      std::cout << nexview::ReadUnattendedStatus() << '\n';
      return 0;
    }
    const bool enabled = command == "--unattended-enable";
    std::string error;
    if (!nexview::SetServiceAutostart(enabled, error)) {
      std::cerr << error << '\n';
      return 1;
    }
    std::cout << (enabled
        ? "Unattended host enabled for boot startup with the GUI's device ID and password.\n"
        : "Unattended host disabled.\n");
    return 0;
  }

  if (command == "--service-install" || command == "--service-repair") {
    std::filesystem::path service_path = GetSiblingServiceExecutablePath();
    if (service_path.empty()) {
      std::cerr << "Failed to locate NexViewService.exe" << std::endl;
      return 1;
    }
    if (!std::filesystem::exists(service_path)) {
      std::cerr << "Service binary not found: " << service_path.string()
                << std::endl;
      return 1;
    }

    bool success = command == "--service-repair"
                       ? nexview::RepairNexViewService(service_path.wstring())
                       : nexview::InstallNexViewService(service_path.wstring());
    std::cout << (success ? "install ok" : "install failed") << std::endl;
    return success ? 0 : 1;
  }

  if (command == "--purge-unattended-profile") {
    nexview::platform::SingleInstanceGuard gui;
    std::string error;
    if (gui.TryAcquire(nexview::platform::InstanceRole::kClient, error) !=
            nexview::platform::InstanceResult::kAcquired ||
        nexview::SharedHostIdentity::GuiPresent() ||
        nexview::QueryNexViewServiceRegistration(GetSiblingServiceExecutablePath().wstring()) !=
            nexview::ServiceRegistrationState::not_installed) {
      std::cerr << "Close NexView and remove its service before deleting the machine profile.\n";
      return 1;
    }
    const auto result = nexview::unattended_detail::RemovePrivateDirectory(
        nexview::UnattendedDataPath());
    if (result) std::cerr << "Could not delete the machine profile (Win32 " << result << ").\n";
    return result == ERROR_SUCCESS ? 0 : 1;
  }

  if (command == "--service-uninstall") {
    bool success = nexview::UninstallNexViewService();
    std::cout << (success ? "uninstall ok" : "uninstall failed") << std::endl;
    return success ? 0 : 1;
  }

  if (command == "--service-start") {
    bool success = nexview::StartNexViewService();
    std::cout << (success ? "start ok" : "start failed") << std::endl;
    return success ? 0 : 1;
  }

  if (command == "--service-stop") {
    bool success = nexview::StopNexViewService();
    std::cout << (success ? "stop ok" : "stop failed") << std::endl;
    return success ? 0 : 1;
  }

  if (command == "--service-sas") {
    std::cout << nexview::QueryNexViewService("sas") << std::endl;
    return 0;
  }

  if (command == "--service-ping") {
    std::cout << nexview::QueryNexViewService("ping") << std::endl;
    return 0;
  }

  if (command == "--service-check") {
    // Do not expose the private heartbeat or its credentials.
    const auto probe = [](const char* request) {
      return nlohmann::json::parse(nexview::QueryNexViewService(request, 500), nullptr, false);
    };
    int result = 1;
    const auto deadline = GetTickCount64() + 12000;
    do {
      const auto ping = probe("ping");
      result = 1;
      if (ping.is_object() && ping.value("reply", "") == "pong") {
        if (ping.value("version", "") != NEXVIEW_VERSION) return 2;
        const auto host = probe("host-presence");
        result = 3;
        if (host.is_object() && host.value("ok", false)) {
          if (host.value("version", "") != NEXVIEW_VERSION) return 2;
          if (host.value("online", false)) return 0;
          result = 4;
        }
      }
      Sleep(250);
    } while (GetTickCount64() < deadline);
    return result;
  }

  if (command == "--service-status") {
    std::cout << nexview::QueryNexViewService("status") << std::endl;
    return 0;
  }

  PrintServiceCliUsage();
  return 1;
}

}  // namespace
#endif

static bool HasArgument(int argc, char* argv[], const char* argument) {
  for (int i = 1; i < argc; ++i) {
    if (std::strcmp(argv[i], argument) == 0) return true;
  }
  return false;
}

static nexview::platform::InstanceResult AcquireInstance(
    nexview::platform::SingleInstanceGuard& guard,
    nexview::platform::InstanceRole role) {
  std::string error;
  const auto result = guard.TryAcquire(role, error);
  if (result == nexview::platform::InstanceResult::kAlreadyRunning) {
    std::cerr << "NexView is already running for this user.\n";
  } else if (result == nexview::platform::InstanceResult::kError) {
    std::cerr << "NexView cannot start: " << error << '\n';
  }
  return result;
}

static int ExitForExistingInstance(
    nexview::platform::InstanceResult result, bool interactive_launch) {
  if (interactive_launch &&
      result == nexview::platform::InstanceResult::kAlreadyRunning) {
    std::string error;
    if (!nexview::platform::RequestInstanceActivation(error)) {
      std::cerr << error << '\n';
#ifdef _WIN32
      MessageBoxW(nullptr,
                  L"NexView is already running, but its window could not be "
                  L"activated.\n\nIt may still be starting or be running in "
                  L"another Windows session. Please check the system tray.",
                  L"NexView", MB_OK | MB_ICONINFORMATION | MB_SETFOREGROUND);
#endif
    }
  }
  return result == nexview::platform::InstanceResult::kAlreadyRunning ? 0 : 1;
}

static int RunApplication(int argc, char* argv[], bool login_launch) {
  // The instance guards are held before any configuration or logger is opened.
  auto path_manager = std::make_unique<nexview::PathManager>("NexView");
  nexview::InitLogger(path_manager->GetLogPath().string());

#ifdef _WIN32
#if NEXVIEW_PORTABLE
  // The first configuration save runs before the GUI creates its cache.
  path_manager->CreateDirectories(path_manager->GetCachePath());
#endif
  nexview::get_logger()->info(
      "NexView executable: {}",
      std::filesystem::path(nexview::platform::CurrentExecutablePath()).u8string());
#endif

  if (HasArgument(argc, argv, "--child")) {
    // Compatibility with a supervisor from an older, still-running build.
    nexview::Render render;
    return render.Run(login_launch);
  }

#ifdef _WIN32
  TryStartManagedWindowsService();
#endif

  bool enable_daemon = false;
  if (path_manager) {
    std::string cache_path = path_manager->GetCachePath().string();
    nexview::ConfigCenter config_center(cache_path + "/config.ini");
    enable_daemon = config_center.IsEnableDaemon();
#if defined(__APPLE__) || (defined(__linux__) && !defined(__OHOS__))
    if (!config_center.MigrateAutostart()) {
      nexview::get_logger()->warn(
          "Could not migrate the legacy autostart entry");
    }
#endif
  }

#ifdef __linux__
  // The headless supervisor owns the display and application lifetime. A
  // detached daemon would outlive its display; systemd can restart the whole
  // session instead.
  if (std::getenv("NEXVIEW_HEADLESS_ACTIVE") ||
      nexview::HeadlessConsole::Instance().active()) enable_daemon = false;

  auto& runtime_daemon = nexview::platform::LinuxRuntimeDaemon::Instance();
  runtime_daemon.Initialize(
      argc, argv, !std::getenv("NEXVIEW_HEADLESS_ACTIVE") &&
                      !nexview::HeadlessConsole::Instance().active());
#elif defined(_WIN32)
  auto& runtime_daemon = nexview::platform::WindowsRuntimeDaemon::Instance();
  runtime_daemon.Initialize();
#elif defined(__APPLE__)
  auto& runtime_daemon = nexview::platform::MacRuntimeDaemon::Instance();
  runtime_daemon.Initialize(argc, argv);
#endif
#if defined(__linux__) || defined(_WIN32) || defined(__APPLE__)
  std::string daemon_error;
  if (!runtime_daemon.SetEnabled(enable_daemon, daemon_error)) {
    nexview::get_logger()->warn("Could not start daemon: {}", daemon_error);
  }
#endif
  nexview::Render render;
  const int result = render.Run(login_launch);
#if defined(__linux__) || defined(_WIN32) || defined(__APPLE__)
  runtime_daemon.Shutdown(result != 0);
#endif
  return result;
}

int main(int argc, char* argv[]) {
#if defined(__APPLE__) || (defined(__linux__) && !defined(__OHOS__))
  if (argc == 2 && std::strcmp(argv[1], "--autostart-migrate") == 0) {
    nexview::PathManager paths("NexView");
    const auto config = paths.GetCachePath() / "config.ini";
    std::error_code error;
    if (!std::filesystem::exists(config, error))
      return !error && nexview::platform::MigrateLegacyAutostart("NexView") ? 0 : 1;
    nexview::platform::SingleInstanceGuard client;
    std::string reason;
    const auto acquired = client.TryAcquire(nexview::platform::InstanceRole::kClient, reason);
    if (acquired == nexview::platform::InstanceResult::kAlreadyRunning)
      return nexview::ConfigCenter::MigrateAutostartWhileRunning(config.string()) ? 0 : 1;
    if (acquired != nexview::platform::InstanceResult::kAcquired) return 1;
    nexview::InitLogger(paths.GetLogPath().string(), "nexview-autostart-cli");
    return nexview::ConfigCenter(config.string()).MigrateAutostart() ? 0 : 1;
  }
#endif
#ifdef __APPLE__
  if (argc >= 2 &&
      std::strcmp(argv[1], nexview::platform::kMacDaemonArgument) == 0) {
    return nexview::platform::RunMacRuntimeDaemon(argc, argv);
  }
#endif
#ifdef _WIN32
  if (argc >= 2 &&
      std::strcmp(argv[1], nexview::platform::kWindowsDaemonArgument) == 0) {
    return nexview::platform::RunWindowsRuntimeDaemon();
  }
  // Apply in every GUI process, including legacy --child launches. The watcher
  // keeps the default shutdown priority so it ends before this remote host.
  const DWORD shutdown_error = nexview::ConfigureWindowsShutdownOrder(
      nexview::WindowsShutdownRole::host);
  if (shutdown_error != ERROR_SUCCESS) {
    std::cerr << "Could not configure Windows host shutdown order, error="
              << shutdown_error << '\n';
  }
#endif
#ifdef __linux__
  // Run before GUI, configuration, logging or display initialization.
  if (argc >= 2 &&
      std::strcmp(argv[1], nexview::platform::kLinuxDaemonArgument) == 0) {
    return nexview::platform::RunLinuxRuntimeDaemon(argc, argv);
  }
  if (argc == 2 &&
      std::strcmp(argv[1], nexview::kLinuxPrivacyGuardArgument) == 0) {
    return nexview::RunLinuxPrivacyGuard();
  }
  auto& console = nexview::HeadlessConsole::Instance();
  if (argc == 2 && std::strcmp(argv[1], "--headless-help") == 0) {
    nexview::PathManager paths("NexView");
    CSimpleIniA config;
    config.SetUnicode(true);
    config.LoadFile((paths.GetCachePath() / "config.ini").string().c_str());
    const auto language = config.GetLongValue(
        "Settings", "language", nexview::ConfigCenter::kSystemLanguageSetting);
    console.SetLanguage(static_cast<int>(nexview::ConfigCenter::LanguageFromSetting(language)));
    std::cout << console.Text("console_cli_help");
    return 0;
  }
#endif
#ifdef _WIN32
  if (argc > 1 && std::strcmp(argv[1], "--unattended-host") == 0) {
    // Internal service entry point: never elevate an ordinary invocation into
    // a SYSTEM host, and never open the GUI or the per-user daemon here.
    if (argc != 4 || !nexview::IsLocalSystemProcess() ||
        !nexview::RepairUnattendedDirectory(false) ||
        (!nexview::IsUnattendedEnabled() &&
         !nexview::SharedHostIdentity::GuiPresent()))
      return 1;
    const std::string name(argv[2]);
    if (name.rfind("Global\\NexViewUnattendedStop-", 0) != 0) return 1;
    const std::wstring wide_name(name.begin(), name.end());
    HANDLE stop = OpenEventW(SYNCHRONIZE, FALSE, wide_name.c_str());
    if (!stop) return 1;
    const std::string lifetime_name(argv[3]);
    nexview::ServiceLifetimeWatcher lifetime;
    if (!lifetime.Start(
            std::wstring(lifetime_name.begin(), lifetime_name.end()))) {
      CloseHandle(stop);
      return 1;
    }
    // Runtime members can log during construction. Select the protected host
    // log before constructing Render, not after its logger has already opened.
    const auto log_directory = nexview::UnattendedLogPath();
    if (log_directory.empty()) {
      CloseHandle(stop);
      return 1;
    }
    nexview::InitLogger(log_directory.string());
    nexview::Render render;
    // Older registered services do not provide a progress event.
    HANDLE heartbeat = OpenEventW(EVENT_MODIFY_STATE, FALSE,
                                  (wide_name + L".heartbeat").c_str());
    const int result = render.RunUnattended(stop, heartbeat);
    if (heartbeat) CloseHandle(heartbeat);
    CloseHandle(stop);
    return result;
  }
  // Installer maintenance must not start the GUI or the process supervisor.
  if (argc == 2 && (std::strcmp(argv[1], "--autostart-migrate") == 0 ||
                    std::strcmp(argv[1], "--autostart-uninstall") == 0)) {
    nexview::PathManager paths("NexView");
    nexview::InitLogger(paths.GetLogPath().string(),
                          "nexview-autostart-cli");
    const bool success =
        std::strcmp(argv[1], "--autostart-migrate") == 0
            ? nexview::MigrateServiceAutostart(false)
            : nexview::platform::RemoveInstalledAutostart("NexView");
    return success ? 0 : 1;
  }
  if (argc == 2 &&
      std::strcmp(argv[1], nexview::kSlintRendererProbeArgument) == 0) {
    return nexview::RunSlintRendererProbe();
  }
  if (argc > 1 && IsServiceCliCommand(argv[1])) {
    EnsureConsoleForCli();
    nexview::platform::SingleInstanceGuard cli_instance;
    // Unattended changes acquire this lease in the shared GUI/CLI entry point.
    const bool unattended_change = std::strcmp(argv[1], "--unattended-enable") == 0 ||
        std::strcmp(argv[1], "--unattended-disable") == 0;
    if (!unattended_change &&
        AcquireInstance(cli_instance, nexview::platform::InstanceRole::kServiceCli) !=
            nexview::platform::InstanceResult::kAcquired) return 1;
    nexview::PathManager paths("NexView");
    nexview::InitLogger(paths.GetLogPath().string(), "nexview-service-cli");
    return HandleServiceCliCommand(argv[1]);
  }
#endif

  using nexview::platform::InstanceResult;
#if NEXVIEW_HAS_UPDATER
  // Installer CLI commands above stay available during maintenance. Ordinary
  // launches (including daemon restarts) must not reopen the installation.
  try {
    if (nexview::updater::MaintenanceActive(nexview::updater::ExecutablePath()))
      return 0;
  } catch (const std::exception& error) {
    std::cerr << "Cannot check update maintenance: " << error.what() << '\n';
    return 1;
  }
#endif
  using nexview::platform::InstanceRole;
  nexview::platform::SingleInstanceGuard launcher_instance;
  nexview::platform::SingleInstanceGuard client_instance;
  const bool login_launch = HasArgument(argc, argv, "--autostart");
  const bool child = HasArgument(argc, argv, "--child");
  if (!child) {
    const auto result = AcquireInstance(launcher_instance, InstanceRole::kLauncher);
    if (result != InstanceResult::kAcquired)
      return ExitForExistingInstance(result, !login_launch);
  }
  const auto result = AcquireInstance(client_instance, InstanceRole::kClient);
  if (result != InstanceResult::kAcquired)
    return ExitForExistingInstance(result, !child && !login_launch);

#ifdef __linux__
  const int exit_code = nexview::RunWithLinuxDisplay(
      argc, argv, [&] { return RunApplication(argc, argv, login_launch); }, [&] {
        nexview::PathManager paths("NexView");
        if (console.Enable(paths.GetLogPath(), paths.GetCachePath() / "config.ini")) return true;
        std::cerr << "无法初始化日志或控制台，启动失败。\n";
        return false;
      });
  if (console.active()) {
    console.Notify(exit_code == 0 ? console.Text("console_exited")
        : console.Text("console_stopped") + " " + std::to_string(exit_code) +
          "; " + console.Text("console_log_file") + ": " + console.diagnostic_path());
  }
  return exit_code;
#else
  return RunApplication(argc, argv, login_launch);
#endif
}
