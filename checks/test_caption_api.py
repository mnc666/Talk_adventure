"""Only use with the standalone local gateway fixture and checks.fake_adapter."""
import os
import unittest

import test_beta as fixture


class CaptionApiTests(unittest.TestCase):
    def test_read_only_authenticated_configuration(self):
        if os.getenv("BETA_FIXTURE_ONLY") != "1":
            self.skipTest("Requires isolated gateway fixture")
        path = "/v1/captions/status"
        self.assertEqual(fixture.invoke(path, method="GET").status_code, 401)
        with fixture.requests.Session() as admin:
            fixture.prompt(admin, "/admin/login", name="admin", password=os.environ["AdminPassword"])
            invite = fixture.prompt(admin, "/admin", label="caption-" + fixture.uid()[:10],
                                    count=1, vision=0, speech=0, caption=1)
            code = fixture.CODE.search(invite)[0]
        session = fixture.invoke("/v1/beta/activate", json=fixture.installation(code)).json()
        previous = fixture.quota(session)
        for _ in range(2):
            result = fixture.invoke(path, session, method="GET")
            self.assertEqual(result.status_code, 200)
            self.assertEqual(result.json(), {"asr": True, "translation": False})
            self.assertEqual(result.headers["Cache-Control"], "no-store")
        self.assertEqual(fixture.quota(session), previous)


if __name__ == "__main__":
    unittest.main()
