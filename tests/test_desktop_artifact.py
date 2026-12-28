"""Exercise desktop artifact collection against synthetic files (no builds or uploads)."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

WORKFLOW = Path(__file__).resolve().parents[1] / ".github/workflows/windows.yml"


class DesktopArtifactTests(unittest.TestCase):
    def collect(self, platform, files):
        source = WORKFLOW.read_text()
        # The collection block follows the build and is at the end of its shell step.
        script = source.split('          mkdir -p out\n', 1)[1].split('      - uses:', 1)[0]
        script = 'set -e\nmkdir -p out\n' + '\n'.join(line[10:] for line in script.splitlines())
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for name, content in files.items():
                (root / name).write_bytes(content)
            result = subprocess.run(['bash', '-c', script], cwd=root,
                                    env={**os.environ, 'RUNNER_OS': platform},
                                    capture_output=True, text=True)
            return result.returncode, sorted(x.name for x in (root / 'out').iterdir())

    def test_missing(self):
        self.assertNotEqual(self.collect('Windows', {})[0], 0)

    def test_empty(self):
        self.assertNotEqual(self.collect('Windows', {'Mivo.msi': b''})[0], 0)

    def test_windows(self):
        self.assertEqual(self.collect('Windows', {'Mivo.msi': b'fixture'}), (0, ['Mivo.msi']))

    def test_wrong_platform(self):
        self.assertNotEqual(self.collect('macOS', {'Mivo.msi': b'fixture'})[0], 0)

    def test_mac(self):
        self.assertEqual(self.collect('macOS', {'Mivo.dmg': b'fixture'}), (0, ['Mivo.dmg']))


if __name__ == '__main__':
    unittest.main()
