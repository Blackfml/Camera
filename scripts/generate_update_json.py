#!/usr/bin/env python3
"""Gera o update.json consumido pelo atualizador in-app a partir de um APK."""
import argparse
import hashlib
import json
import os
import sys


def sha256_file(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser(description="Gera update.json para o Camera")
    parser.add_argument("--apk", required=True, help="Caminho do APK de release")
    parser.add_argument("--out", required=True, help="Caminho do update.json de saída")
    parser.add_argument("--version-code", required=True, type=int)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--apk-name", default="", help="Nome do asset no GitHub Release")
    parser.add_argument("--notes", default="", help="Notas de atualização (texto)")
    args = parser.parse_args()

    if not os.path.isfile(args.apk):
        print(f"APK não encontrado: {args.apk}", file=sys.stderr)
        return 1
    if args.version_code <= 0:
        print("version-code deve ser positivo", file=sys.stderr)
        return 1

    apk_name = args.apk_name.strip() or os.path.basename(args.apk)
    if "/" in apk_name or "\\" in apk_name or not apk_name.endswith(".apk"):
        print(f"Nome de APK inválido: {apk_name}", file=sys.stderr)
        return 1

    data = {
        "versionCode": args.version_code,
        "versionName": args.version_name.strip(),
        "apk": apk_name,
        "sha256": sha256_file(args.apk),
        "size": os.path.getsize(args.apk),
        "notes": args.notes.strip(),
    }
    out_dir = os.path.dirname(os.path.abspath(args.out))
    if out_dir:
        os.makedirs(out_dir, exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    print(
        f"update.json gerado: versionCode={data['versionCode']} "
        f"versionName={data['versionName']} apk={data['apk']} "
        f"size={data['size']} sha256={data['sha256']}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
