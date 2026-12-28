import io
import subprocess
import unittest
from contextlib import redirect_stdout
from unittest.mock import MagicMock, patch

import run_device


class AttachTests(unittest.TestCase):
    def test_launcher_never_requests_an_ark_key(self):
        with patch("sys.stdin.isatty", return_value=True), patch.dict(run_device.os.environ, {}, clear=True), \
                patch.object(run_device.getpass, "getpass", return_value="test-only") as ask:
            run_device.configure(False)
            ask.assert_not_called()
            run_device.configure(True)
            self.assertEqual(ask.call_count, 3)
            self.assertTrue(all("讯飞" in c.args[0] for c in ask.call_args_list))
            self.assertNotIn("ARK_API_KEY", run_device.os.environ)

    def invoke(self, state, routes, *, xfyun=False, ise=False):
        calls = []

        def adb(*args, **kwargs):
            if args == ("adb", "devices"):
                return "List of devices attached\nphone\tdevice\n"
            self.assertEqual(args[:3], ("adb", "-s", "phone"))
            action = args[3:]
            calls.append(action)
            if action == ("shell", "pm", "path", run_device.PACKAGE):
                return "package:/data/app/example/base.apk"
            if action == ("reverse", "--list"):
                return next(routes)
            return ""

        argv = ["run_device.py", "--attach"] + (["--xfyun"] if xfyun else [])
        with redirect_stdout(io.StringIO()), patch("sys.argv", argv), \
                patch.object(run_device, "find_adb", return_value="adb"), \
                patch.object(run_device, "command", side_effect=adb), \
                patch.object(run_device, "gateway_status", return_value=state), \
                patch.object(run_device, "speech_status", return_value=dict(ISE=ise, ASR=False, ITS=False)), \
                patch.object(run_device, "configure") as configure, \
                patch.object(run_device.server, "create_server") as create, \
                patch.object(run_device, "serve_attached") as serve:
            run_device.run()
        self.assertEqual(configure.call_count, int(state is None))
        self.assertEqual(create.call_count, int(state is None))
        self.assertEqual(serve.call_count, int(state is None))
        return [action for action in calls if action[:3] != ("shell", "pm", "path")
                and action != ("reverse", "--list")]

    def test_attach_never_installs_or_restarts_the_app(self):
        self.assertEqual(self.invoke(None, iter(["", "UsbFfs tcp:8787 tcp:8787"])), [
            ("reverse", "--no-rebind", "tcp:8787", "tcp:8787"),
            ("reverse", "--remove", "tcp:8787"),
        ])

    def test_reuse_service_and_leave_existing_route_in_place(self):
        for state in (True, None):
            self.assertEqual(self.invoke(state, iter(["UsbFfs tcp:8787 tcp:8787"])), [])
        self.assertEqual(self.invoke(True, iter(["UsbFfs tcp:8000 tcp:8000"])), [
            ("reverse", "--no-rebind", "tcp:8787", "tcp:8787")
        ])

    def test_disconnection_ends_attach_session(self):
        http = MagicMock()
        with patch.object(run_device.time, "monotonic", side_effect=[0, 6]), \
                patch.object(run_device, "command", side_effect=subprocess.CalledProcessError(1, "adb")), \
                redirect_stdout(io.StringIO()):
            run_device.serve_attached(http, ["adb", "-s", "phone"])
        http.handle_request.assert_called_once()

    def test_xfyun_cannot_silently_reuse_vision_only_server(self):
        with self.assertRaisesRegex(RuntimeError, "未配置讯飞评测"):
            self.invoke(True, iter([""]), xfyun=True)
        self.assertEqual(self.invoke(False, iter(["UsbFfs tcp:8787 tcp:8787"]), xfyun=True, ise=True), [])

    def test_speech_probe_uses_separate_endpoint_and_strict_booleans(self):
        with patch.object(run_device, "_probe", return_value={"ISE": True, "ASR": "false"}) as probe:
            self.assertEqual(run_device.speech_status(), {"ISE": True, "ASR": False, "ITS": False})
            probe.assert_called_once_with("/health/speech")

    def test_health_only_accepts_boolean_configuration(self):
        for body, expected in [(b'{"configured":true}', True), (b'{"configured":false}', False),
                               (b'{"configured":"false"}', None), (b"not JSON", None)]:
            with patch.object(run_device, "HTTPConnection") as client:
                response = client.return_value.getresponse.return_value
                response.status = 200
                response.read.return_value = body
                self.assertIs(run_device.gateway_status(), expected)
                client.return_value.request.assert_called_once_with("GET", "/health")
                client.return_value.close.assert_called_once()
