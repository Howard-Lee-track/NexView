#include "version_checker.h"

#include <nlohmann/json.hpp>

#include "rd_log.h"
#include "updater/update_core.h"
#include "updater/update_platform.h"

namespace nexview {

std::optional<VersionInfo> CheckUpdate() {
  if (!updater::UpdateSourceConfigured()) return std::nullopt;
  const auto platform = updater::PlatformKey(updater::ExecutablePath());
  const auto manifest = updater::FetchReleaseManifest();
  const auto envelope = updater::SignedDownload(manifest, platform);
  const auto artifact = updater::VerifyEnvelope(envelope, updater::PublicKey(), platform, "0.0.0");
  const auto payload = nlohmann::json::parse(
      nlohmann::json::parse(envelope).at("payload").get<std::string>());
  VersionInfo info{};
  info.version = artifact.version;
  info.release_name = "NexView " + info.version;
  info.release_notes = payload.value("notes", std::string{});
  info.update_envelope = envelope;
  info.download_url = artifact.url;
  return info;
}

}  // namespace nexview
