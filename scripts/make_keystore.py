#!/usr/bin/env python3
"""
Makes the app's signing key from one secret phrase, the SIGNING_SEED repository secret.

The same phrase always gives the same key and certificate, so no key file has to be stored
anywhere: GitHub keeps the phrase as a secret, and you keep a copy of it as your backup.
Anyone without the phrase can't make an APK that installs over yours.

Usage: SIGNING_SEED=... python3 make_keystore.py out.p12
Prints the keystore password on stdout.
"""
import hashlib
import os
import sys
from datetime import datetime, timezone

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

E = 65537
SMALL_PRIMES = [p for p in range(3, 2000) if all(p % d for d in range(2, int(p ** 0.5) + 1))]


class Drbg:
    """A counter-mode SHA-256 stream: fixed output for a fixed seed."""

    def __init__(self, key: bytes, label: bytes):
        self.key, self.label, self.n = key, label, 0

    def read(self, size: int) -> bytes:
        out = b""
        while len(out) < size:
            out += hashlib.sha256(self.key + self.label + self.n.to_bytes(8, "big")).digest()
            self.n += 1
        return out[:size]


def is_probable_prime(n: int, rng: Drbg, rounds: int = 48) -> bool:
    for p in SMALL_PRIMES:
        if n % p == 0:
            return n == p
    d, s = n - 1, 0
    while d % 2 == 0:
        d //= 2
        s += 1
    for _ in range(rounds):
        a = 2 + int.from_bytes(rng.read(len(str(n))), "big") % (n - 3)
        x = pow(a, d, n)
        if x in (1, n - 1):
            continue
        for _ in range(s - 1):
            x = pow(x, 2, n)
            if x == n - 1:
                break
        else:
            return False
    return True


def prime(rng: Drbg, bits: int) -> int:
    while True:
        c = int.from_bytes(rng.read(bits // 8), "big")
        c |= (3 << (bits - 2)) | 1
        if (c - 1) % E != 0 and is_probable_prime(c, rng):
            return c


def main() -> None:
    seed = os.environ.get("SIGNING_SEED", "")
    if len(seed) < 20:
        sys.exit("SIGNING_SEED is missing or shorter than 20 characters")
    master = hashlib.scrypt(seed.encode(), salt=b"hisaab-signing-v1", n=2 ** 17, r=8, p=1,
                            maxmem=256 * 1024 * 1024, dklen=32)
    p = prime(Drbg(master, b"p"), 1536)
    q = prime(Drbg(master, b"q"), 1536)
    if p == q:
        sys.exit("unlucky seed, choose another")
    n = p * q
    lam = (p - 1) * (q - 1) // __import__("math").gcd(p - 1, q - 1)
    d = pow(E, -1, lam)
    key = rsa.RSAPrivateNumbers(
        p, q, d, rsa.rsa_crt_dmp1(d, p), rsa.rsa_crt_dmq1(d, q), rsa.rsa_crt_iqmp(p, q),
        rsa.RSAPublicNumbers(E, n),
    ).private_key()

    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Hisaab")])
    cert = (
        x509.CertificateBuilder()
        .subject_name(name).issuer_name(name).public_key(key.public_key())
        .serial_number(1)
        .not_valid_before(datetime(2026, 1, 1, tzinfo=timezone.utc))
        .not_valid_after(datetime(2076, 1, 1, tzinfo=timezone.utc))
        .sign(key, hashes.SHA256())  # RSA PKCS#1 v1.5: the same bytes every time
    )
    password = hashlib.sha256(master + b"store-password").hexdigest()[:32]
    data = pkcs12.serialize_key_and_certificates(
        b"hisaab", key, cert, None, serialization.BestAvailableEncryption(password.encode()))
    with open(sys.argv[1], "wb") as f:
        f.write(data)
    print(password)


if __name__ == "__main__":
    main()
