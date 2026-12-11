"""Build isolated Win32 pipe tests with MSVC. Run in a VS developer shell."""
from pathlib import Path
import subprocess, tempfile, sys

tests = Path(__file__).resolve().parent
base = tests.parent / "src/platform/windows/service"
repo = tests.parents[2]
packages = repo.parent / "build-env/desktop-tools/.xmake/packages"
include = next(packages.glob("n/nlohmann_json/v3.11.3/*/include"))
prefix = base.relative_to(repo).as_posix() + "/local_host_channel."
def read(ext):
    if "--baseline" in sys.argv:
        return subprocess.check_output(["git","show","c7b50e8:"+prefix+ext],cwd=repo).decode()
    return (base / ("local_host_channel."+ext)).read_text(encoding="utf8")

with tempfile.TemporaryDirectory() as tmp:
    out = Path(tmp)
    h = read("h").replace(" private:", " public:")
    cpp = read("cpp").replace('#include "rd_log.h"', '#define LOG_WARN(...) ((void)0)')
    # Use the real queue/codec and connected I/O loop with pre-connected test
    # handles. No service is launched and no production pipe is opened.
    cpp = "\n".join(line for line in cpp.splitlines() if "worker_ = std::thread" not in line)
    if "void LocalHostChannel::Pump(" not in cpp:
        start = cpp.index("    Handle read_event")
        end = cpp.index("    if (server_) DisconnectNamedPipe",start)
        pump = cpp[start:end].replace("pipe.value", "pipe")
        cpp = cpp[:cpp.index("void LocalHostChannel::Run()")] + "void LocalHostChannel::Pump(HANDLE pipe) {\n" + pump + "\n}\n}\n"
        h = h.replace("void Run();","void Run(); void Pump(HANDLE pipe);")
    (out/"local_host_channel.h").write_text(h,encoding="utf8")
    (out/"channel.cpp").write_text(cpp,encoding="utf8")
    subprocess.run(["cl","/nologo","/EHsc","/std:c++20","/O2","/utf-8","/DNOMINMAX",
                    "/I"+str(include),"/I"+tmp,"channel.cpp",str(tests/"local_host_channel_test.cpp"),
                    "advapi32.lib","wtsapi32.lib","/Fe:test.exe"],cwd=out,check=True)
    args = ["--baseline"] if "--baseline" in sys.argv else []
    subprocess.run([str(out/"test.exe"), *args],cwd=out,check=True,timeout=90)
