from pathlib import Path
import unittest

script = (Path(__file__).resolve().parents[1] / "scripts/windows/nsis_script.nsi").read_text(encoding="utf-8")

class InstallerSafety(unittest.TestCase):
    def test_machine_install_location(self):
        keys = [s.strip() for s in script.splitlines() if s.strip().startswith("InstallDirRegKey")]
        key = r"Software\Microsoft\Windows\CurrentVersion\Uninstall" + "\\" + "$"+"{UNINSTALL_REG_KEY}"
        self.assertEqual(keys, [f'InstallDirRegKey HKLM "{key}" "InstallLocation"'])

    def test_keep_unrelated_files(self):
        recursive = [s.strip() for s in script.splitlines() if s.strip().lower().startswith("rmdir /r")]
        self.assertEqual(recursive, [])

    def test_explicit_dll_inventory(self):
        self.assertFalse(any("*.dll" in s for s in script.splitlines() if s.strip().startswith("File ")))
        for name in ("slint_cpp.dll","wgc_plugin.dll"):
            self.assertIn('Delete "$INSTDIR\\' + name + '"',script.split('Section "Uninstall"')[1].split("SectionEnd")[0])

if __name__ == "__main__":
    unittest.main()
