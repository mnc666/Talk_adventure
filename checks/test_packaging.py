"""Offline boundary checks. No Docker daemon, device, cloud account or real key is needed."""
import os
from pathlib import Path
import subprocess
import sys
import shutil
import tempfile
import unittest
from zipfile import ZipFile

import yaml

ROOT = Path(__file__).resolve().parents[1]
BUILD = Path(os.environ.get("ENGLISHWEI_BUILD", ROOT / "englishwei/build"))


class PackagingTests(unittest.TestCase):
    def test_compose_scope(self):
        config = yaml.safe_load((ROOT / "deploy/compose.yaml").read_text("utf8"))
        services = config["services"]
        self.assertEqual({"edge":["443:443"]}, {k:v["ports"] for k,v in services.items() if v.get("ports")})
        self.assertTrue(config["networks"]["private"]["internal"])
        self.assertEqual(["private"], services["database"]["networks"])
        self.assertEqual(services["edge"]["networks"]["entry"]["ipv4_address"],
                         services["api"]["environment"]["TrustedProxy"])
        self.assertEqual("service_completed_successfully", services["api"]["depends_on"]["migrate"]["condition"])
        for key in config["secrets"]:
            readers = {name for name,svc in services.items() if key in svc.get("secrets",[])}
            expected = {"AdapterSecret":{"adapter","api","migrate"}, "AdminPassword":{"api"},
                        "DbPassword":{"database","migrate","api"}}.get(key, {"adapter"})
            self.assertEqual(expected,readers,key)
        self.assertNotIn("entry",services["adapter"]["networks"])

    def test_adapter_packaged_prompt_paths(self):
        with tempfile.TemporaryDirectory() as tmp:
            work = Path(tmp) / "app/backend"
            work.mkdir(parents=True)
            raw = Path("englishwei/src/main/res/raw")
            target = work.parent / raw
            target.mkdir(parents=True)
            for source in (ROOT/raw).glob("vision_*.txt"):
                shutil.copyfile(source,target/source.name)
            shutil.copyfile(ROOT/"backend/prompts.py",work/"prompts.py")
            subprocess.run([sys.executable,"-B","-c","from prompts import build_prompt; "
                            "assert all(build_prompt(s) for s in ('BASIC','INTERMEDIATE','ADVANCED'))"],
                           check=True, cwd=work)

    def test_android_apk(self):
        # Check the regular Debug build only. Local QA certificate resources must stay outside it.
        apk = BUILD / "outputs/apk/debug/englishwei-debug.apk"
        routes = {"v1/beta/activate", "v1/explorations/describe", "v1/pronunciation/assess",
                  "v1/captions/transcribe", "v1/captions/translate"}
        unexpected = {"ark.cn-beijing.volces.com", "doubao-seed-evolving", "ARK_API_KEY", "XFYUN_API_KEY",
                      "127.0.0.1:8787", "localhost:51390", "ArkSettingsDialog"}
        found = set()
        with ZipFile(apk) as z:
            self.assertEqual(1,z.namelist().count("assets/manifest.json"))
            self.assertFalse(any("localtest.cer" in name for name in z.namelist()))
            for name in z.namelist():
                if name.endswith((".dex",".arsc",".xml",".txt")):
                    data = z.read(name)
                    found.update(s for s in routes | unexpected
                                 if s.encode() in data or s.encode("utf-16le") in data)
        self.assertEqual(routes,found)


if __name__ == "__main__":
    unittest.main()
