# Third-party notices

MiniRTC's original source is licensed under `LGPL-3.0-only`; see `LICENSE`.
Third-party terms continue to apply to their respective code.

| Bundled code | Location | Terms |
| --- | --- | --- |
| WebRTC-derived code | `src/common`, `src/qos`, selected RTP/RTCP files, `h264_bitstream_parser.*` | `thirdparty/webrtc/LICENSE` and `thirdparty/webrtc/PATENTS` |
| inih | `src/inih` | `src/inih/LICENSE` |
| NVIDIA interface headers | `thirdparty/nvcodec/interface` | `thirdparty/nvcodec/interface/LICENSE` |
| NVIDIA SDK samples | `src/media/nvcodec` | Redistribution must be verified against the EULA supplied with the exact SDK version |

External runtime dependencies are declared in `xmake.lua` and `thirdparty/`.
UPnP support is always built and uses GUPnP IGD, GUPnP, GSSDP, libsoup,
libxml2, libpsl, nghttp2 and SQLite, with platform-dependent support libraries.
Locally bundled package archives retain their license texts. See
`NEXVIEW_SOURCE.md` for the archives included with this copy.

Binary products embedding MiniRTC must provide the
applicable dependency licenses and notices at the product release layer and
satisfy LGPL/MPL source-availability and relinking obligations.

The NVIDIA sample files explicitly refer to an associated SDK EULA, but their
SDK version is not recorded. Their source redistribution permission must be
confirmed before the repository can be treated as license-complete. Codec
patent rights also require separate product review.
