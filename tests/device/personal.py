"""Your own device addresses and names, from .personal_info/ (see its README). Falls back to the example files."""
import json, os

_DIR = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), ".personal_info")


def load(name):
    """name is "tv" or "stick"."""
    for file in (f"{name}-settings.json", f"{name}-settings.example.json"):
        path = os.path.join(_DIR, file)
        if os.path.exists(path):
            with open(path, encoding="utf-8-sig") as f:
                return json.load(f)
    raise SystemExit(f"no {name} settings in {_DIR}")


def serial(settings):
    return f"{settings['host']}:{settings.get('adb_port') or 5555}"
