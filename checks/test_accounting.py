"""Isolated PostgreSQL checks. Shift dates of this test's reservation only, never the system clock."""
import os
import requests
import unittest

import psycopg
from test_beta import audio, installation, invoke, prompt, quota, uid, CODE


class LedgerTests(unittest.TestCase):
    def setUp(self):
        if os.getenv("BETA_FIXTURE_ONLY") != "1" or os.getenv("PGHOST") != "127.0.0.1":
            raise RuntimeError("Use a dedicated local PostgreSQL test database")
        self.db = psycopg.connect(autocommit=True)
        self.addCleanup(self.db.close)
        admin = requests.Session()
        self.addCleanup(admin.close)
        prompt(admin, "/admin/login", name="admin", password=os.environ["AdminPassword"])
        body = prompt(admin, "/admin",label="ledger-"+uid(),count=1,vision=1,speech=1,caption=1)
        self.session = invoke("/v1/beta/activate",json=installation(CODE.search(body)[0])).json()
        self.tester = self.session["testerId"]
        self.assertTrue(self.db.execute('SELECT "Label" FROM "Testers" WHERE "Id"=%s',
                                       (self.tester,)).fetchone()[0].startswith("ledger-"))

    def start(self):
        return invoke("/v1/captions/transcribe",self.session,json=dict(requestId=uid(),revision=1,
                       videoId=uid(),consentVersion=1,audio=audio()))

    def test_midnight_and_retry(self):
        job = self.start().json()["jobId"]
        self.assertEqual(1,quota(self.session)["CAPTION"]["reserved"])
        self.assertEqual(429,self.start().status_code)
        with self.db.transaction():
            for table in ("Days","Ledger"):
                self.db.execute(f'UPDATE "{table}" SET "Day"="Day"-1 WHERE "TesterId"=%s',(self.tester,))
            self.db.execute('UPDATE "Jobs" SET "RetryAt"=now() WHERE "Id"=%s AND "TesterId"=%s',(job,self.tester))
        for _ in range(3):
            r=invoke("/v1/jobs/"+job,self.session,method="GET")
            self.assertEqual("READY",r.json()["status"])
            self.assertNotIn("nonce",r.text)
        self.assertEqual(0,quota(self.session)["CAPTION"]["used"])
        self.assertEqual((1,0),self.db.execute('SELECT "Used","Reserved" FROM "Days" WHERE "TesterId"=%s',
                                                (self.tester,)).fetchone())
        self.assertEqual(202,self.start().status_code)
        self.assertEqual(1,quota(self.session)["CAPTION"]["reserved"])

    def test_repeated_submit_does_not_change_ledger(self):
        request=dict(requestId=uid(),revision=1,targetType="PHRASE",english="a cup of",audio=audio())
        ids={invoke("/v1/pronunciation/assess",self.session,json=request).json()["jobId"] for _ in range(10)}
        self.assertEqual(1,len(ids))
        self.assertEqual((1,1),self.db.execute('SELECT COUNT(*),COUNT(DISTINCT "JobId") FROM "Ledger" WHERE "TesterId"=%s',
                                               (self.tester,)).fetchone())
        row=self.db.execute('SELECT "ProtectedResult" FROM "Jobs" WHERE "TesterId"=%s',(self.tester,)).fetchone()[0]
        self.assertNotIn("coffee",row)
        self.assertNotIn("a cup of",row)
        self.assertNotIn(request["audio"],row)
        self.assertEqual(1,quota(self.session)["SPEECH"]["used"])


if __name__ == "__main__":
    unittest.main()
