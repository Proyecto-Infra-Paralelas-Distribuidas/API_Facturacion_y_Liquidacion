"""Inventario heurístico. Identifica rutas y tipos de hallazgo sin imprimir valores."""

import re
from pathlib import Path

root = Path(__file__).resolve().parents[1] / "evidencia" / "avance3"
patterns = {
    "clave privada": r"-----BEGIN [A-Z ]*PRIVATE KEY-----",
    "token JWT": r"\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}",
    "token GitHub": r"\b(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,})",
    "ID AWS": r"\b(?:AKIA|ASIA)[A-Z0-9]{16}\b",
    "clave pública SSH": r"ssh-ed25519\s+AAAAC3[A-Za-z0-9+/]{25,}",
    "URL firmada": r"(?:[?&]|&amp;)(?:Signature|X-Amz-Signature)=[A-Za-z0-9%_~\-]{20,}",
    "contraseña explícita": r"""(?mi)^\s*(?:DB_PASSWORD|POSTGRES_PASSWORD|AWS_SECRET_ACCESS_KEY)\s*[:=]\s*["']?[A-Za-z0-9_-]{12,}["']?\s*$""",
    "kubeconfig": r"(?m)^\s*(?:client-key-data|client-certificate-data):\s+[A-Za-z0-9+/]{40,}",
}
files = sorted(path for path in root.rglob("*") if path.is_file() and not path.is_symlink()
               and not path.name.startswith("fase-08-auditoria-evidencias"))
findings = []
for path in files:
    name = path.relative_to(root)
    data = path.read_bytes()
    if not data:
        findings.append(f"archivo vacío: {name}")
    if path.name in {".env", "kubeconfig", "credenciales.json", "db-password"} or (
        ".tfstate" in path.name or path.suffix in {".tfplan", ".dump", ".pem", ".backup"}
    ):
        findings.append(f"nombre sensible: {name}")
    if data.startswith(b"PGDMP"):
        findings.append(f"respaldo PostgreSQL: {name}")
    if b"\x00" in data:
        continue
    text = data.decode("utf-8", errors="replace")
    for label, pattern in patterns.items():
        for match in re.finditer(pattern, text):
            line = text.count("\n", 0, match.start()) + 1
            findings.append(f"{label}: {name}:{line}")
print(f"Archivos examinados: {len(files)}")
print(f"Tamaño total: {sum(p.stat().st_size for p in files)} bytes")
print(f"Coincidencias y archivos vacíos: {len(findings)}")
for finding in findings:
    print(finding)
for required in ("prueba-persistencia.txt", "health-navegador.png"):
    status = "presente" if any(p.name == required for p in files) else "ausente"
    print(f"{required}: {status}")
