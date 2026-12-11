#ifndef NEXVIEW_PLATFORM_AUTOSTART_BACKEND_H_
#define NEXVIEW_PLATFORM_AUTOSTART_BACKEND_H_

#include <string>

namespace nexview::platform {

std::string GetAutostartExecutablePath();
bool EnableAutostart(const std::string& app_name,
                     const std::string& executable_path);
bool DisableAutostart(const std::string& app_name);
bool IsAutostartEnabled(const std::string& app_name);
// Upgrade existing login entries for this installation without enabling startup.
bool MigrateLegacyAutostart(const std::string& app_name);

}  // namespace nexview::platform

#endif  // NEXVIEW_PLATFORM_AUTOSTART_BACKEND_H_
