#ifndef NEXVIEW_PLATFORM_PATH_BACKEND_H_
#define NEXVIEW_PLATFORM_PATH_BACKEND_H_

#include <filesystem>
#include <string>

namespace nexview::platform {

std::filesystem::path GetExecutableDirectory();
std::filesystem::path GetConfigPath(const std::string& app_name);
std::filesystem::path GetCachePath(const std::string& app_name);
std::filesystem::path GetLogPath(const std::string& app_name);

}  // namespace nexview::platform

#endif  // NEXVIEW_PLATFORM_PATH_BACKEND_H_
