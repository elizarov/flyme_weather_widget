"""Run the production converter with the same pure-Java checks used on Android."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

PROJECT = Path(__file__).resolve().parents[2]


class WeatherConditionsTest(unittest.TestCase):
    def test_provider_conversions(self):
        java_home = os.environ.get("JAVA_HOME")
        studio = Path("/Applications/Android Studio.app/Contents/jbr/Contents/Home")
        java = Path(java_home) / "bin" if java_home else studio / "bin"
        compiler = str(java / "javac") if (java / "javac").is_file() else shutil.which("javac")
        runtime = str(java / "java") if (java / "java").is_file() else shutil.which("java")
        self.assertTrue(compiler and runtime, "JDK 17+ is required for conversion checks")
        sources = [PROJECT / "widget/src/main/java/me/elizarov/weather/WeatherCondition.java",
                   PROJECT / "widget/src/androidTest/java/me/elizarov/weather/WeatherConditionChecks.java"]
        with tempfile.TemporaryDirectory() as output:
            subprocess.run([compiler, "--release", "17", "-encoding", "UTF-8", "-d", output, *map(str, sources)], check=True)
            subprocess.run([runtime, "-cp", output, "me.elizarov.weather.WeatherConditionChecks"], check=True)
