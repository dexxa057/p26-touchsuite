"""Verify the official Shizuku artifacts and unpack the bytecode for the SDK-only build."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
import subprocess
import sys
import tempfile

VERSION = "13.1.5"
CACHE = Path(__file__).resolve().parents[1] / "build" / ("shizuku-" + VERSION)
ARTIFACTS = {
    "api": "4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b",
    "provider": "b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3",
    "shared": "4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635",
    "aidl": "33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963",
    "annotation": "97dc45afefe3a1e421da42b8b6e9f90491477c45fc6178203e3a5e8a05ee8553",
}


def fetch(key, digest):
    if key == "annotation":
        url = "https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.3.0/annotation-1.3.0.jar"
        path = CACHE / "annotation.jar"
    else:
        url = f"https://repo.maven.apache.org/maven2/dev/rikka/shizuku/{key}/{VERSION}/{key}-{VERSION}.aar"
        path = CACHE / (key + ".aar")
    if not path.exists():
        with tempfile.NamedTemporaryFile(dir=CACHE) as f:
            subprocess.run(["curl", "-fsS", "--max-time", "90", "--retry", "2", url, "-o", f.name], check=True)
            data = Path(f.name).read_bytes()
            if sha256(data).hexdigest() != digest:
                raise ValueError(f"Unexpected digest for {url}")
            path.write_bytes(data)
    data = path.read_bytes()
    if sha256(data).hexdigest() != digest:
        raise ValueError(f"Cached dependency failed verification: {path}")
    if key == "annotation":
        return data
    with ZipFile(BytesIO(data)) as archive:
        return archive.read("classes.jar")


if __name__ == "__main__":
    CACHE.mkdir(parents=True, exist_ok=True)
    out = Path(sys.argv[1])
    out.mkdir(exist_ok=True)
    for name, checksum in ARTIFACTS.items():
        (out / (name + ".jar")).write_bytes(fetch(name, checksum))
