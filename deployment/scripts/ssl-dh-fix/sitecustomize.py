# Drop finite-field DHE ciphers from every client TLS context.
# Some MOH servers prefer DHE with a 1024-bit DH key, which OpenSSL 3 rejects
# (DH_KEY_TOO_SMALL). Without DHE the handshake falls back to ECDHE; SECLEVEL stays 2.
import ssl as _ssl
_CIPHERS = "@SECLEVEL=2:ECDH+AESGCM:ECDH+CHACHA20:ECDH+AES:!aNULL:!eNULL:!aDSS:!SHA1:!AESCCM:!kDHE"
_orig_new = _ssl.SSLContext.__new__
def _new(cls, protocol=None, *args, **kwargs):
    if protocol is None:
        protocol = _ssl.PROTOCOL_TLS
    ctx = _orig_new(cls, protocol, *args, **kwargs)
    if protocol != _ssl.PROTOCOL_TLS_SERVER:
        try:
            ctx.set_ciphers(_CIPHERS)
        except Exception:
            pass
    return ctx
_ssl.SSLContext.__new__ = _new
