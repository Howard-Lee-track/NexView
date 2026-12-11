#include "updater/update_core.h"
#include "package_patch.h"
#include "update_signature.h"

#include <app_version.h>
#include <httplib.h>
#include <nlohmann/json.hpp>
#include <openssl/evp.h>
#include <openssl/rand.h>

#include <array>
#include <fstream>
#include <memory>
#include <stdexcept>
#include <vector>

#ifndef NEXVIEW_UPDATE_PUBLIC_KEY
#define NEXVIEW_UPDATE_PUBLIC_KEY ""
#endif
#ifndef NEXVIEW_VERSION
#define NEXVIEW_VERSION "0.0.0"
#endif
#ifndef NEXVIEW_UPDATE_REPOSITORY
#define NEXVIEW_UPDATE_REPOSITORY ""
#endif

namespace nexview::updater {
namespace {
constexpr std::uint64_t kMaxPackageSize = 2ULL * 1024 * 1024 * 1024;
constexpr const char* kRepository = NEXVIEW_UPDATE_REPOSITORY;
constexpr const char* kGitHub = "https://github.com";

std::string Hex(const unsigned char* data, std::size_t length) {
  constexpr char digits[] = "0123456789abcdef";
  std::string result;
  for (std::size_t i = 0; i < length; ++i) {
    result += digits[data[i] >> 4];
    result += digits[data[i] & 15];
  }
  return result;
}

std::string ExpectedFilename(const std::string& platform, const std::string& version) {
  if (version.empty() || version.find_first_not_of("0123456789.-") != std::string::npos)
    throw std::runtime_error("Invalid release filename version");
  if (platform == "windows-x64") return "nexview-win-x64-v" + version + ".exe";
  if (platform == "windows-x64-portable")
    return "nexview-win-x64-portable-v" + version + ".zip";
  if (platform == "macos-x64" || platform == "macos-arm64")
    return "nexview-" + platform + "-v" + version + ".pkg";
  for (const std::string arch : {"amd64", "arm64"}) {
    if (platform == "linux-" + arch)
      return "nexview-linux-" + arch + "-v" + version + ".deb";
    if (platform == "linux-" + arch + "-virtual-desktop-xfce")
      return "nexview-virtual-desktop-xfce-linux-" + arch + "-v" + version + ".deb";
  }
  throw std::runtime_error("Unsupported update platform");
}

std::string ReleasePath() { return "/" + std::string(kRepository) + "/releases/"; }

std::string ReleaseUrl(const std::string& version, const std::string& filename) {
  return kGitHub + ReleasePath() + "download/v" + version + "/" + filename;
}

Artifact VerifyPackageMetadata(Artifact value) {
  if (!value.size || value.size > kMaxPackageSize || !IsLowerHex(value.sha256, 64))
    throw std::runtime_error("Invalid update package metadata");
  return value;
}

// Public GitHub Releases redirect to GitHub's asset CDN. Follow only HTTPS
// links issued by GitHub for this repository and its known asset hosts.
void ReadGitHub(std::string url, const std::function<bool(const char*, std::size_t)>& consume,
                int timeout_seconds) {
  for (int hop = 0; hop < 5; ++hop) {
    if (url.rfind("https://", 0) != 0 || url.find_first_of("\r\n\\#") != std::string::npos)
      throw std::runtime_error("Invalid GitHub update redirect");
    const auto path_at = url.find('/', 8);
    if (path_at == std::string::npos) throw std::runtime_error("Missing update path");
    const auto origin = url.substr(0, path_at);
    const auto path = url.substr(path_at);
    if ((origin == kGitHub && path.rfind(ReleasePath(), 0) != 0) ||
        (origin != kGitHub && origin != "https://release-assets.githubusercontent.com" &&
         origin != "https://objects.githubusercontent.com"))
      throw std::runtime_error("Unexpected GitHub update host");
    httplib::Client client(origin);
    client.set_connection_timeout(10);
    client.set_read_timeout(30);
    client.set_max_timeout(timeout_seconds * 1000);
    client.set_follow_location(false);
#if defined(__linux__)
    for (const char* bundle : {"/etc/ssl/certs/ca-certificates.crt", "/etc/pki/tls/certs/ca-bundle.crt"}) {
      if (fs::exists(bundle)) { client.set_ca_cert_path(bundle); break; }
    }
#endif
    bool reading = false;
    const auto response = client.Get(path, [&](const httplib::Response& headers) {
      reading = headers.status == 200;
      return reading || (headers.status >= 300 && headers.status < 400);
    }, [&](const char* data, std::size_t length) { return !reading || consume(data, length); });
    if (!response) throw std::runtime_error("GitHub update download failed");
    if (response->status == 200) return;
    url = response->get_header_value("Location");
    if (url.rfind("/", 0) == 0 && url.rfind("//", 0) != 0) url = origin + url;
  }
  throw std::runtime_error("Too many GitHub update redirects");
}
}  // namespace

std::string PublicKey() { return NEXVIEW_UPDATE_PUBLIC_KEY; }
std::string BuildVersion() { return NEXVIEW_VERSION; }
bool UpdateSourceConfigured() { return *kRepository && IsLowerHex(PublicKey(), 64); }

std::string FetchReleaseManifest() {
  if (!UpdateSourceConfigured()) throw std::runtime_error("Update source is not configured");
  std::string result;
  ReadGitHub(kGitHub + ReleasePath() + "latest/download/nexview-update.json",
             [&](const char* bytes, std::size_t size) {
    if (size > 128 * 1024 - result.size()) return false;
    result.append(bytes, size);
    return true;
  }, 30);
  return result;
}
std::string PathUtf8(const fs::path& path) { return path.u8string(); }

Artifact VerifyEnvelope(const std::string& envelope, const std::string& public_key,
                        const std::string& platform, const std::string& current_version) {
  if (envelope.size() > 65536) throw std::runtime_error("Update envelope is too large");
  const auto wrapper = nlohmann::json::parse(envelope);
  const auto payload = wrapper.at("payload").get<std::string>();
  if (!VerifySignature(payload, wrapper.at("signature").get<std::string>(), public_key))
    throw std::runtime_error("Update signature verification failed");
  const auto value = nlohmann::json::parse(payload);
  if (value.at("schema") != 1) throw std::runtime_error("Unsupported update schema");
  Artifact artifact;
  artifact.platform = value.at("platform").get<std::string>();
  artifact.version = value.at("version").get<std::string>();
  artifact.filename = value.at("filename").get<std::string>();
  artifact.url = value.at("url").get<std::string>();
  artifact.sha256 = value.at("sha256").get<std::string>();
  if (!value.at("size").is_number_unsigned()) throw std::runtime_error("Invalid package size");
  artifact.size = value.at("size").get<std::uint64_t>();
  if (artifact.platform != platform || platform.find("portable") != std::string::npos ||
      !IsValidAppVersion(current_version) || !IsValidAppVersion(artifact.version) ||
      !IsNewerVersion(current_version, artifact.version))
    throw std::runtime_error("Update platform/version does not match this installation");
  if (!*kRepository || artifact.filename != ExpectedFilename(platform, artifact.version) ||
      artifact.url != ReleaseUrl(artifact.version, artifact.filename))
    throw std::runtime_error("Invalid update package metadata");
  if (value.contains("delta")) {
    const auto& delta = value.at("delta");
    PackageDelta entry;
    entry.base_version = delta.at("base_version").get<std::string>();
    entry.base_sha256 = delta.at("base_sha256").get<std::string>();
    entry.filename = delta.at("filename").get<std::string>();
    entry.sha256 = delta.at("sha256").get<std::string>();
    if (!delta.at("size").is_number_unsigned() || !delta.at("base_size").is_number_unsigned())
      throw std::runtime_error("Invalid update patch size");
    entry.size = delta.at("size").get<std::uint64_t>();
    entry.base_size = delta.at("base_size").get<std::uint64_t>();
    if (!IsValidAppVersion(entry.base_version) ||
        !IsNewerVersion(entry.base_version, artifact.version) ||
        entry.filename != artifact.filename + ".from-" + entry.base_version + ".zst" ||
        !IsLowerHex(entry.base_sha256, 64) || !IsLowerHex(entry.sha256, 64) ||
        !entry.base_size || entry.base_size > kMaxPatchBase ||
        !entry.size || entry.size >= artifact.size || artifact.size > kMaxPatchBase) {
      throw std::runtime_error("Invalid update patch metadata");
    }
    // Validate the base filename even for signed metadata before using it in a path.
    ExpectedFilename(platform, entry.base_version);
    artifact.delta = std::move(entry);
  }
  return VerifyPackageMetadata(std::move(artifact));
}

std::string PlatformKey(const fs::path& executable, bool portable) {
#if defined(_WIN32) && (defined(_M_X64) || defined(__x86_64__))
  (void)executable;
  return portable ? "windows-x64-portable" : "windows-x64";
#elif defined(__APPLE__)
  (void)executable; (void)portable;
#if defined(__aarch64__) || defined(__arm64__)
  return "macos-arm64";
#else
  return "macos-x64";
#endif
#elif defined(__linux__) && !defined(__OHOS__)
  (void)portable;
#if defined(__aarch64__)
  std::string key = "linux-arm64";
#elif defined(__x86_64__)
  std::string key = "linux-amd64";
#else
  return {};
#endif
  std::ifstream marker(executable.parent_path() / "package-name");
  std::string package;
  if (!std::getline(marker, package)) return {};
  if (package == "nexview-virtual-desktop-xfce") key += "-virtual-desktop-xfce";
  else if (package != "nexview") return {};
  return key;
#else
  (void)executable; (void)portable;
  return {};
#endif
}

std::string DownloadUrl(const std::string& manifest, const std::string& platform,
                        const std::string& version) {
  if (!*kRepository) return {};
  try {
    const auto filename = ExpectedFilename(platform, version);
    const auto signed_artifact = VerifyEnvelope(SignedDownload(manifest, platform), PublicKey(), platform, "0.0.0");
    if (signed_artifact.version == version && signed_artifact.filename == filename)
      return signed_artifact.url;
  } catch (const std::exception&) {}
  return {};
}

std::string SignedDownload(const std::string& manifest, const std::string& platform) {
  try {
    return nlohmann::json::parse(manifest).at("downloads").at(platform).at("update").dump();
  } catch (const std::exception&) { return {}; }
}

std::string Sha256(const std::string& value) {
  unsigned char digest[EVP_MAX_MD_SIZE];
  unsigned int size = 0;
  if (EVP_Digest(value.data(), value.size(), digest, &size, EVP_sha256(), nullptr) != 1)
    throw std::runtime_error("SHA-256 failed");
  return Hex(digest, size);
}

void VerifyPackage(const fs::path& file, const Artifact& artifact) {
  std::ifstream input(file, std::ios::binary);
  std::unique_ptr<EVP_MD_CTX, decltype(&EVP_MD_CTX_free)> context(EVP_MD_CTX_new(), EVP_MD_CTX_free);
  if (!input || !context || EVP_DigestInit_ex(context.get(), EVP_sha256(), nullptr) != 1)
    throw std::runtime_error("Cannot read update package");
  std::array<char, 65536> buffer{};
  std::uint64_t total = 0;
  while (input.read(buffer.data(), buffer.size()) || input.gcount()) {
    const auto size = static_cast<std::size_t>(input.gcount());
    total += size;
    if (total > artifact.size || EVP_DigestUpdate(context.get(), buffer.data(), size) != 1)
      throw std::runtime_error("Update package size/hash failed");
  }
  unsigned char digest[EVP_MAX_MD_SIZE];
  unsigned int size = 0;
  if (!input.eof() || total != artifact.size ||
      EVP_DigestFinal_ex(context.get(), digest, &size) != 1 || Hex(digest, size) != artifact.sha256)
    throw std::runtime_error("Update package verification failed");
}

static void DownloadVerified(const Artifact& artifact, const fs::path& destination,
                             std::atomic<int>& progress, const std::atomic<bool>& cancel) {
  std::ofstream file(destination, std::ios::binary | std::ios::trunc);
  if (!file) throw std::runtime_error("Cannot create update download");
  std::uint64_t received = 0;
  ReadGitHub(artifact.url, [&](const char* data, std::size_t length) {
        if (cancel.load() || length > artifact.size - received) return false;
        file.write(data, static_cast<std::streamsize>(length));
        received += length;
        progress.store(static_cast<int>(received * 100 / artifact.size));
        return static_cast<bool>(file);
      }, 30 * 60);
  file.close();
  if (!file || received != artifact.size || cancel.load())
    throw std::runtime_error(cancel.load() ? "Update cancelled" : "Update download failed");
  VerifyPackage(destination, artifact);
}

void DownloadPackage(const Artifact& artifact, const fs::path& destination,
                     std::atomic<int>& progress, const std::atomic<bool>& cancel,
                     const fs::path& patch_base) {
  if (artifact.delta && !patch_base.empty() &&
      artifact.delta->base_version == BuildVersion() && !cancel.load()) {
    const auto& delta = *artifact.delta;
    const auto patch_file = destination.parent_path() / delta.filename;
    try {
      Artifact base;
      base.size = delta.base_size;
      base.sha256 = delta.base_sha256;
      VerifyPackage(patch_base, base);
      Artifact patch;
      patch.size = delta.size;
      patch.sha256 = delta.sha256;
      patch.url = ReleaseUrl(artifact.version, delta.filename);
      DownloadVerified(patch, patch_file, progress, cancel);
      ApplyPackagePatch(patch_base, patch_file, destination, artifact.size, [&] { return cancel.load(); });
      VerifyPackage(destination, artifact);
      std::error_code ignored;
      fs::remove(patch_file, ignored);
      return;
    } catch (const std::exception&) {
      std::error_code ignored;
      fs::remove(patch_file, ignored);
      fs::remove(destination, ignored);
      if (cancel.load()) throw;
      progress = 0;
    }
  }
  if (cancel.load()) throw std::runtime_error("Update cancelled");
  DownloadVerified(artifact, destination, progress, cancel);
}

void CopyPackage(const fs::path& source, const fs::path& destination, const Artifact& artifact) {
  std::ifstream input(source, std::ios::binary);
  std::ofstream output(destination, std::ios::binary | std::ios::trunc);
  if (!input || !output) throw std::runtime_error("Cannot stage installation package");
  std::array<char, 65536> buffer{};
  std::uint64_t copied = 0;
  while (input.read(buffer.data(), buffer.size()) || input.gcount()) {
    const auto length = static_cast<std::uint64_t>(input.gcount());
    if (length > artifact.size - copied) throw std::runtime_error("Installation package is too large");
    output.write(buffer.data(), input.gcount());
    if (!output) throw std::runtime_error("Cannot write installation package");
    copied += length;
  }
  output.close();
  if (!input.eof() || !output || copied != artifact.size)
    throw std::runtime_error("Installation package is incomplete");
  VerifyPackage(destination, artifact);
}

std::string ReadText(const fs::path& file, std::size_t maximum) {
  std::ifstream input(file, std::ios::binary);
  if (!input) throw std::runtime_error("Cannot read update metadata");
  std::string value(maximum + 1, '\0');
  input.read(value.data(), static_cast<std::streamsize>(value.size()));
  value.resize(static_cast<std::size_t>(input.gcount()));
  if (value.size() > maximum || input.bad()) throw std::runtime_error("Invalid update metadata size");
  return value;
}

void WriteText(const fs::path& file, const std::string& text) {
  std::ofstream output(file, std::ios::binary | std::ios::trunc);
  output << text;
  output.close();
  if (!output) throw std::runtime_error("Cannot write update state");
}

std::string RandomId() {
  unsigned char bytes[16];
  if (RAND_bytes(bytes, sizeof(bytes)) != 1) throw std::runtime_error("Cannot generate update ID");
  return Hex(bytes, sizeof(bytes));
}

void ExecuteInstall(const InstallActions& actions) {
  actions.verify();
  actions.wait_for_exit();
  actions.install();
}
}  // namespace nexview::updater
