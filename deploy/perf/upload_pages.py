#!/usr/bin/env python3
"""성능 측정용 사진 연속 업로드 (내 노트북에서 실행, 파이썬 표준 라이브러리만 사용).

폴더의 사진을 파일 이름 순서대로 한 책에 연달아 올리고, 모든 쪽이 교열을 마칠 때까지 지켜본다.

    python3 deploy/perf/upload_pages.py --book 3 --dir ~/Desktop/pages --login 아이디

- 로그인 아이디는 그 책의 주인(제작 담당자)이어야 한다 (관리자는 업로드 불가). 책은 촬영 단계(CAPTURING)
- 비밀번호는 실행 중에 묻는다 (또는 환경변수 DAYSEYE_PASSWORD)
- 순번은 책에 이미 있는 마지막 순번 다음부터 (--start-seq로 지정 가능)
- 결과는 perf-results/upload_책id_시각.csv. 정확한 시간은 EC2에서 ./deploy/perf/report.sh <책 id>
- 사진 1장 = OCR(Google Vision) 1회 + 교열(LLM) 1회 호출 → 비용이 드니 장수를 정해서 올린다
"""
import argparse
import csv
import getpass
import json
import mimetypes
import os
import re
import sys
import time
import urllib.error
import urllib.request
import uuid
from datetime import datetime
from pathlib import Path

DEFAULT_BASE = "https://d3ty5cf7wfp34j.cloudfront.net/api/v1"
MAX_BYTES = 10 * 1024 * 1024
EXTS = {".jpg", ".jpeg", ".png"}
WAITING = {"UPLOADED", "OCR_DONE"}  # 이 상태면 아직 OCR·교열 중


class Api:
    def __init__(self, base, login_id, password):
        self.base = base.rstrip("/")
        self.login_id = login_id
        self.password = password
        self.token = None

    def login(self):
        status, body = self._send("POST", "/auth/login",
                                  json.dumps({"loginId": self.login_id, "password": self.password}).encode(),
                                  "application/json", auth=False)
        if status != 200:
            sys.exit(f"❌ 로그인 실패 ({status}): {body.get('code')} {body.get('message')}")
        self.token = body["accessToken"]
        return body["user"]

    def call(self, method, path, data=None, content_type=None):
        status, body = self._send(method, path, data, content_type)
        if status == 401:  # 액세스 토큰 30분 → 한 번 다시 로그인
            self.login()
            status, body = self._send(method, path, data, content_type)
        return status, body

    def _send(self, method, path, data, content_type, auth=True):
        req = urllib.request.Request(self.base + path, data=data, method=method)
        if content_type:
            req.add_header("Content-Type", content_type)
        if auth and self.token:
            req.add_header("Authorization", f"Bearer {self.token}")
        try:
            with urllib.request.urlopen(req, timeout=60) as res:
                raw = res.read()
                return res.status, json.loads(raw) if raw else {}
        except urllib.error.HTTPError as e:
            raw = e.read()
            try:
                return e.code, json.loads(raw)
            except ValueError:
                return e.code, {"code": "HTTP_" + str(e.code), "message": raw[:200].decode(errors="replace")}


def multipart(fields, file_field, path):
    boundary = uuid.uuid4().hex
    parts = []
    for name, value in fields.items():
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'.encode())
    ctype = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
    parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{file_field}"; '
                 f'filename="{path.name}"\r\nContent-Type: {ctype}\r\n\r\n'.encode())
    parts.append(path.read_bytes())
    parts.append(f"\r\n--{boundary}--\r\n".encode())
    return b"".join(parts), f"multipart/form-data; boundary={boundary}"


def natural_key(p):
    return [int(t) if t.isdigit() else t.lower() for t in re.split(r"(\d+)", p.name)]


def create_book(api, title):
    """프로젝트를 만들고 그 안에 책 1권을 만들어 책 id를 돌려준다"""
    status, project = api.call("POST", "/projects", json.dumps({"name": title[:100]}).encode(), "application/json")
    if status != 201:
        sys.exit(f"❌ 프로젝트를 만들지 못했습니다 ({status}): {project.get('code')} {project.get('message')}")
    status, book = api.call("POST", f"/projects/{project['id']}/books",
                            json.dumps({"title": title[:255]}).encode(), "application/json")
    if status != 201:
        sys.exit(f"❌ 책을 만들지 못했습니다 ({status}): {book.get('code')} {book.get('message')}")
    return book["id"]


def main():
    ap = argparse.ArgumentParser(description="성능 측정용 사진 연속 업로드")
    target = ap.add_mutually_exclusive_group(required=True)
    target.add_argument("--book", type=int, help="이어 올릴 책 id")
    target.add_argument("--new-book", metavar="제목", help="이 이름으로 프로젝트와 책을 새로 만들어 올림 (책 id는 실행 중에 출력)")
    ap.add_argument("--dir", required=True, help="사진 폴더 (jpg·png, 파일 이름 순서로 올림)")
    ap.add_argument("--login", required=True, help="책 주인의 로그인 아이디")
    ap.add_argument("--limit", type=int, default=0, help="최대 장수 (0 = 폴더 전부)")
    ap.add_argument("--start-seq", type=int, default=0, help="첫 순번 (기본: 책의 마지막 순번 + 1)")
    ap.add_argument("--interval", type=float, default=0, help="업로드 사이 쉬는 초 (기본 0 = 연달아)")
    ap.add_argument("--timeout", type=int, default=60, help="교열 완료를 기다리는 최대 분 (기본 60)")
    ap.add_argument("--no-wait", action="store_true", help="올리기만 하고 기다리지 않음")
    ap.add_argument("--yes", action="store_true", help="시작 전 확인을 건너뜀")
    ap.add_argument("--base-url", default=DEFAULT_BASE, help=f"API 주소 (기본 {DEFAULT_BASE})")
    args = ap.parse_args()

    folder = Path(args.dir).expanduser()
    if not folder.is_dir():
        sys.exit(f"❌ 사진 폴더가 없습니다: {folder}\n   실제 사진이 들어 있는 폴더 경로를 --dir에 넣어 주세요 "
                 "(Finder에서 폴더를 터미널로 끌어다 놓으면 경로가 입력됩니다)")
    files = sorted((p for p in folder.iterdir() if p.suffix.lower() in EXTS), key=natural_key)
    too_big = [p for p in files if p.stat().st_size > MAX_BYTES]
    files = [p for p in files if p.stat().st_size <= MAX_BYTES]
    for p in too_big:
        print(f"⚠️  10MB 초과라 건너뜀: {p.name}")
    if args.limit:
        files = files[:args.limit]
    if not files:
        sys.exit("❌ 올릴 사진(jpg·png)이 없습니다")

    password = os.environ.get("DAYSEYE_PASSWORD") or getpass.getpass(f"{args.login} 비밀번호: ")
    api = Api(args.base_url, args.login, password)
    user = api.login()

    if args.new_book:
        start = args.start_seq or 1
        print(f"새 프로젝트·책 '{args.new_book}' ← {user.get('loginId')}")
    else:
        status, book = api.call("GET", f"/books/{args.book}")
        if status != 200:
            sys.exit(f"❌ 책을 읽지 못했습니다 ({status}): {book.get('code')} {book.get('message')}")
        if book.get("status") != "CAPTURING":
            sys.exit(f"❌ 책 상태가 {book.get('status')}입니다. 촬영 단계(CAPTURING)인 책에만 올릴 수 있습니다")
        status, pages = api.call("GET", f"/books/{args.book}/pages")
        existing = pages.get("items", []) if status == 200 else []
        start = args.start_seq or (max((p["seq"] for p in existing), default=0) + 1)
        print(f"책 {args.book} '{book.get('title')}' (이미 {len(existing)}쪽) ← {user.get('loginId')}")
    print(f"사진 {len(files)}장, 순번 {start}~{start + len(files) - 1}, {args.base_url}")
    print(f"→ OCR·교열 API를 각각 약 {len(files)}회 호출합니다 (비용 발생)")
    if not args.yes and input("계속할까요? [y/N] ").strip().lower() != "y":
        sys.exit("취소했습니다")

    if args.new_book:
        args.book = create_book(api, args.new_book)
        print(f"✅ 책을 만들었습니다: 책 id {args.book}  (집계: ./deploy/perf/report.sh {args.book})")

    out_dir = Path("perf-results")
    out_dir.mkdir(exist_ok=True)
    out_path = out_dir / f"upload_{args.book}_{datetime.now():%m%d_%H%M%S}.csv"

    rows = {}  # pageId → 기록
    t0 = time.monotonic()
    for i, path in enumerate(files):
        seq = start + i
        body, ctype = multipart({"seq": seq, "captureMode": "SINGLE"}, "image", path)
        sent = time.monotonic()
        status, res = api.call("POST", f"/books/{args.book}/pages", body, ctype)
        ms = (time.monotonic() - sent) * 1000
        if status == 201:
            rows[res["id"]] = {"pageId": res["id"], "seq": seq, "file": path.name, "uploadMs": round(ms),
                               "uploadedAt": sent - t0, "doneAt": None, "result": ""}
            print(f"  [{i + 1}/{len(files)}] 순번 {seq:>3} {path.name}  {ms:6.0f} ms  → 페이지 {res['id']}")
        else:
            print(f"  [{i + 1}/{len(files)}] 순번 {seq:>3} {path.name}  ❌ {status} {res.get('code')} {res.get('message')}")
            if res.get("code") in ("INVALID_STATE", "FORBIDDEN", "BOOK_NOT_FOUND"):
                break
        if args.interval:
            time.sleep(args.interval)
    upload_secs = time.monotonic() - t0

    if rows:
        ms_list = sorted(r["uploadMs"] for r in rows.values())
        print(f"\n업로드 {len(rows)}장 / {upload_secs:.1f}초, 응답 평균 {sum(ms_list) / len(ms_list):.0f} ms, "
              f"최대 {ms_list[-1]} ms")

    if rows and not args.no_wait:
        print(f"\n교열 완료를 기다리는 중 (5초마다 확인, 최대 {args.timeout}분, Ctrl+C로 그만 보기)")
        deadline = time.monotonic() + args.timeout * 60
        try:
            while time.monotonic() < deadline:
                status, pages = api.call("GET", f"/books/{args.book}/pages")
                if status != 200:
                    print(f"  목록 조회 실패 {status} {pages.get('code')}")
                    time.sleep(5)
                    continue
                now = time.monotonic() - t0
                counts = {}
                for p in pages["items"]:
                    r = rows.get(p["id"])
                    if not r:
                        continue
                    job = p.get("processing") or {}
                    if r["doneAt"] is None:
                        if p["status"] not in WAITING:
                            r["doneAt"], r["result"] = now, "교열건너뜀" if p.get("proofSkipped") else "완료"
                        elif job.get("status") == "FAILED":
                            r["doneAt"], r["result"] = now, f"{job.get('type')} 실패"
                    key = r["result"] or f"{job.get('type', '?')} {job.get('status', '?')}"
                    counts[key] = counts.get(key, 0) + 1
                done = sum(1 for r in rows.values() if r["doneAt"] is not None)
                summary = ", ".join(f"{k} {v}" for k, v in sorted(counts.items()))
                print(f"  {now:6.0f}초  끝남 {done}/{len(rows)}  ({summary})")
                if done == len(rows):
                    break
                time.sleep(5)
        except KeyboardInterrupt:
            print("\n그만 봅니다 (서버 처리는 계속됩니다)")

        finished = [r for r in rows.values() if r["doneAt"] is not None]
        if finished:
            e2e = sorted(r["doneAt"] - r["uploadedAt"] for r in finished)
            print(f"\n끝난 쪽 {len(finished)}/{len(rows)}, 업로드→끝 (5초 단위 근사) 평균 {sum(e2e) / len(e2e):.0f}초, "
                  f"최대 {e2e[-1]:.0f}초, 전체 {max(r['doneAt'] for r in finished):.0f}초")

    with out_path.open("w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["pageId", "seq", "file", "uploadMs", "uploadedSec", "doneSec", "result"])
        for r in rows.values():
            w.writerow([r["pageId"], r["seq"], r["file"], r["uploadMs"], f"{r['uploadedAt']:.1f}",
                        "" if r["doneAt"] is None else f"{r['doneAt']:.1f}", r["result"]])
    print(f"\n기록: {out_path}")
    print(f"정확한 시간(DB 기준)은 EC2에서: ./deploy/perf/report.sh {args.book}")


if __name__ == "__main__":
    main()
