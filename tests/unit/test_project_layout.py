"""The project's shape: modules, device configs, themes and the places they point at.

Plain unittest, standard library only:  python -m unittest discover -s tests/unit -v
These catch the mistakes that otherwise only show up on a TV: a typo in a device's config.xml that silently does
nothing, a theme key the launcher never reads, a Wi-Fi app id that no longer matches the launcher's Wi-Fi button.
"""
import json
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CORE = ROOT / "launcher-core"
DEVICES = {"sony": "sony-bravia", "mitv": "mitv-stick"}
MODULES = ["launcher-core", "launcher-sony", "launcher-mitv", "set-internet"]
SKIP_DIRS = {"backup", "shots", "venv", "build", ".gradle", ".git", "adbkey", "reports", "__pycache__", ".personal_info"}
TEXT_SUFFIXES = {".md", ".py", ".ps1", ".sh", ".java", ".xml", ".gradle", ".toml", ".yml", ".pro", ".properties", ".json", ".txt"}


def config_items(path):
    """{resource name: element tag} for every value in a config.xml."""
    return {e.get("name"): e.tag for e in ET.parse(path).getroot() if e.get("name")}


def source_files():
    for p in ROOT.rglob("*"):
        if p.is_file() and p.suffix in TEXT_SUFFIXES and not (SKIP_DIRS & set(p.relative_to(ROOT).parts)):
            yield p


class GradleLayout(unittest.TestCase):
    def test_settings_includes_every_module(self):
        settings = (ROOT / "settings.gradle").read_text(encoding="utf-8")
        included = set(re.findall(r"include\s+':([\w-]+)'", settings))
        self.assertEqual(included, set(MODULES))

    def test_every_module_has_a_build_file_and_sources(self):
        for m in MODULES:
            with self.subTest(module=m):
                self.assertTrue((ROOT / m / "build.gradle").is_file())
                self.assertTrue((ROOT / m / "src" / "main").is_dir())

    def test_launcher_apps_share_one_application_id(self):
        ids = {re.search(r"applicationId\s+'([^']+)'", (ROOT / f"launcher-{d}" / "build.gradle").read_text(encoding="utf-8")).group(1)
               for d in DEVICES}
        self.assertEqual(ids, {"com.gathin.tvhome"}, "changing it would lose Home, the helpers and the saved settings on the TVs")

    def test_apps_depend_on_core_and_not_on_each_other(self):
        for d in DEVICES:
            text = (ROOT / f"launcher-{d}" / "build.gradle").read_text(encoding="utf-8")
            self.assertIn("project(':launcher-core')", text)
            for other in set(DEVICES) - {d}:
                self.assertNotIn(f"project(':launcher-{other}')", text)

    def test_one_min_sdk_for_everything(self):
        # install-launcher.ps1 reads this number to refuse a TV that is too old before anything is built or sent.
        common = (ROOT / "gradle" / "android-common.gradle").read_text(encoding="utf-8")
        self.assertRegex(common, r"(?m)^\s*minSdk\s+26\b")
        for m in MODULES:
            self.assertNotRegex((ROOT / m / "build.gradle").read_text(encoding="utf-8"), r"minSdk\s+\d")

    def test_launcher_has_no_internet_permission(self):
        for manifest in (CORE / "src/main/AndroidManifest.xml", ROOT / "launcher-sony/src/main/AndroidManifest.xml",
                         ROOT / "launcher-mitv/src/main/AndroidManifest.xml"):
            self.assertNotIn("android.permission.INTERNET", manifest.read_text(encoding="utf-8"), manifest)


class DeviceConfigs(unittest.TestCase):
    def setUp(self):
        self.core = config_items(CORE / "src/main/res/values/config.xml")

    def test_every_override_names_a_real_core_setting(self):
        for d in DEVICES:
            overrides = config_items(ROOT / f"launcher-{d}" / "src/main/res/values/config.xml")
            self.assertTrue(overrides, f"{d} overrides nothing")
            for name, tag in overrides.items():
                with self.subTest(device=d, key=name):
                    self.assertIn(name, self.core, "a typo here would silently do nothing")
                    self.assertEqual(tag, self.core[name], "same kind of value as the core default")

    def test_device_specific_values_are_not_left_in_the_core(self):
        # ElementTree drops comments, so explanations that mention a Sony package do not count.
        core_xml = ET.tostring(ET.parse(CORE / "src/main/res/values/config.xml").getroot(), encoding="unicode")
        for needle in ("com.sony.", "sunnyplus", "Sony Bravia", "MiTv Stick"):
            self.assertNotIn(needle, core_xml, "belongs in launcher-sony or launcher-mitv")


class Themes(unittest.TestCase):
    def test_theme_keys_are_read_by_the_launcher(self):
        config_java = (CORE / "src/main/java/com/gathin/tvhome/Config.java").read_text(encoding="utf-8")
        for theme in ROOT.glob("devices/*/theme.json"):
            data = json.loads(theme.read_text(encoding="utf-8"))
            for key in data:
                with self.subTest(theme=theme.parent.name, key=key):
                    self.assertIn(f'"{key}"', config_java, "the launcher never reads this key")


class SetInternet(unittest.TestCase):
    """Set Internet (once wifi-app): the launchers' network button opens it by names the TVs have stored."""

    def test_launcher_wifi_button_points_at_an_activity_the_app_declares(self):
        core = (CORE / "src/main/res/values/config.xml").read_text(encoding="utf-8")
        target = re.search(r'name="wifi_app"[^>]*>([^<]+)<', core).group(1)
        package, activity = target.split("/")
        build = (ROOT / "set-internet/build.gradle").read_text(encoding="utf-8")
        self.assertIn(f"applicationId '{package}'", build)
        manifest = (ROOT / "set-internet/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn(f'android:name="{activity}"', manifest)

    def test_ids_the_tvs_store_are_unchanged(self):
        build = (ROOT / "set-internet/build.gradle").read_text(encoding="utf-8")
        self.assertIn("applicationId 'com.gathin.tvwifi'", build, "the TVs' grants, theme.json and the launchers' wifi_app use it")
        self.assertIn("namespace 'com.gathin.tvwifi'", build)
        self.assertNotIn("applicationIdSuffix", build, "the TV and phone builds share the id")

    def test_tv_build_has_no_tile_and_phone_build_has_an_icon(self):
        main = (ROOT / "set-internet/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
        phone = (ROOT / "set-internet/src/phone/AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertNotIn("category.LAUNCHER", main, "on a TV it is opened only by the network button")
        self.assertNotIn("LEANBACK_LAUNCHER", main)
        self.assertIn("android.intent.category.LAUNCHER", phone)
        self.assertTrue((ROOT / "set-internet/src/phone/res/mipmap-anydpi-v26/ic_launcher.xml").is_file())

    def test_build_script_and_ci_name_the_module(self):
        for p in (ROOT / "scripts/build.ps1", ROOT / ".github/workflows/ci.yml"):
            text = p.read_text(encoding="utf-8")
            self.assertIn("set-internet", text, p.name)
            self.assertNotIn("wifi-app", text, p.name)


class Housekeeping(unittest.TestCase):
    def test_no_leftover_upstream_name(self):
        legacy = "clean" + "your" + "tv"  # spelled in two parts so this file does not match itself
        for p in source_files():
            with self.subTest(file=str(p.relative_to(ROOT))):
                self.assertNotIn(legacy, p.read_text(encoding="utf-8", errors="ignore").lower())

    def test_python_tools_compile(self):
        for p in list((ROOT / "tools").glob("*.py")) + list((ROOT / "tests").rglob("*.py")):
            with self.subTest(file=p.name):
                compile(p.read_text(encoding="utf-8"), str(p), "exec")

    def test_debloat_lists_exist_for_every_restore_script(self):
        for device in DEVICES.values():
            folder = ROOT / "devices" / device
            self.assertTrue((folder / "restore.ps1").is_file())
            self.assertTrue((folder / "baseline-disabled.txt").is_file())
            self.assertTrue(list(folder.glob("batch*.txt")), f"{device} has no batch lists")


if __name__ == "__main__":
    unittest.main()
