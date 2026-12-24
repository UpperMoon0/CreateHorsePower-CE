"""Read the machine-written Java Properties.store restart evidence."""
from pathlib import Path
import re

_ESCAPED = re.compile(r"\\(u[0-9a-fA-F]{4}|.)")
_ESCAPE_MAP = {"t": "\t", "n": "\n", "r": "\r", "f": "\f"}

def _unescape(value: str) -> str:
    def replacement(match: re.Match[str]) -> str:
        token = match.group(1)
        if token.startswith("u"):
            if len(token) != 5:
                raise ValueError("Malformed Java Properties Unicode escape")
            return chr(int(token[1:], 16))
        return _ESCAPE_MAP.get(token, token)
    return _ESCAPED.sub(replacement, value)


def properties(path: Path) -> dict[str, str]:
    """CHP writes ASCII identifier keys and one escaped value per physical line.

    Properties.store emits e.g. minecraft\:horse for namespaced values.
    Do not compare escaped storage bytes with logical identifiers.
    """
    result = {}
    for line in path.read_text(encoding="iso-8859-1").splitlines():
        if not line or line.startswith(("#", "!")):
            continue
        key, sep, value = line.partition("=")
        if not sep or not re.fullmatch(r"[\w.-]+", key):
            raise ValueError(f"Unexpected restart evidence key: {key!r}")
        if key in result:
            raise ValueError(f"Duplicate restart evidence key: {key!r}")
        result[key] = _unescape(value)
    return result
