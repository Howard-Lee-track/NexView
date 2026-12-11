#ifndef _PATH_MANAGER_H_
#define _PATH_MANAGER_H_

#include <filesystem>
#include <string>

namespace nexview {

class PathManager {
 public:
  explicit PathManager(const std::string& app_name);

  std::filesystem::path GetConfigPath();

  std::filesystem::path GetCachePath();

  std::filesystem::path GetLogPath();

  bool CreateDirectories(const std::filesystem::path& p);

 private:
  std::string app_name_;
};
}  // namespace nexview
#endif
