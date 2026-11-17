# Day's eye 서버

시각장애인용 DAISY 도서 제작 서비스의 백엔드(Spring Boot)입니다. 앱(Flutter)과 웹(React)이 호출하는 REST API를 제공하고, AI 워커와는 DB의 작업 큐(`jobs` 테이블)로 연결됩니다.

## 저장소 구성

| 저장소 | 내용 |
| --- | --- |
| [days-eye-server](https://github.com/Day-s-eye/days-eye-server) (이 저장소) | REST API, 작업 큐 등록, 메일 발송 |
| [days_eye_app](https://github.com/Day-s-eye/days_eye_app) | 촬영·검수 앱 (Flutter) |
| [days-eye-web](https://github.com/Day-s-eye/days-eye-web) | 웹 (React) |
| [AI](https://github.com/Day-s-eye/AI) | OCR·교열·DAISY 변환 워커 (Python, `jobs` 테이블 폴링) |

## 기술 스택

- Java 21, Spring Boot 4.1, Gradle
- Spring Web, Validation, Data JPA, Security, JWT, springdoc-openapi
- MySQL 8.4 + Flyway (스키마는 Flyway가 관리)
- 파일 저장: S3 (로컬은 RustFS, 2단계에서 docker compose에 추가)
- 테스트: JUnit 5, Testcontainers

## 문서

| 문서 | 내용 |
| --- | --- |
| `docs/api/openapi.yaml` | API 명세 (OpenAPI 3.1, 38개 엔드포인트). **구현의 기준** |
| `docs/api/ALL_APIS.md` | 같은 명세를 읽기 쉽게 정리한 문서 (공통 규칙, 오류 코드, API별 메모) |
| `docs/erd/days_eye_erd.dbml` | ERD 15개 테이블과 Flyway에서 추가할 제약 |
| `docs/infra/` | 운영 환경 (EC2 + docker compose, CloudFront, RDS, S3) |
| `CLAUDE.md`, `docs/prompts.md` | 개발 작업 지침과 단계별 진행 순서 |

## API 기본 정보

- 기본 경로: `/api/v1`
- 인증: `Authorization: Bearer <액세스 토큰>`
- 로컬 실행 후 Swagger: `http://localhost:8080/api/swagger-ui.html` (운영에서는 CloudFront 주소 뒤 `/api/swagger-ui.html`)

## 로컬 실행

준비: JDK 21, Docker Desktop

```
docker compose up -d        # MySQL 8.4 + RustFS(로컬 S3), 버킷 자동 생성 (데이터는 볼륨에 유지)
./gradlew bootRun           # local 프로필, http://localhost:8080
curl http://localhost:8080/api/v1/health
```

- 처음 실행하면 Flyway가 테이블 15개(V1)와 첫 관리자(V2)를 만듭니다. 로컬 관리자: `admin` / `Admin1234!` (로컬 전용)
- Swagger: `http://localhost:8080/api/swagger-ui.html` (인증이 필요한 API는 오른쪽 위 Authorize에 액세스 토큰 입력)
- RustFS(로컬 S3): S3 주소 `http://localhost:9000`, 웹 콘솔 `http://localhost:9001/rustfs/console/` (localadmin / localadmin123, 버킷 `days-eye-local`)
- 메일: 로컬은 보내지 않고 서버 로그에 `[로컬 메일]`로 출력
- 로그: 줄마다 `[요청 ID]`. 응답 헤더 `X-Request-Id`와 같은 값이라 오류 신고 때 이 값으로 로그를 찾습니다
- 테스트: `./gradlew test` (Testcontainers가 MySQL 8.4를 따로 띄움, Docker 필요)
- DB를 처음 상태로: `docker compose down -v` (로컬 데이터 삭제)

## 운영 배포 (EC2)

처음 만들 때는 **[docs/infra/배포_가이드.md](docs/infra/배포_가이드.md)** 를 순서대로 따라 한다 (S3 → 보안 그룹 → RDS → EC2 → `.env` → 배포 → CloudFront → cron).
그 뒤 업데이트는 `develop` → `main` 머지 후 EC2에서:

```
cd ~/days-eye-server
./deploy/deploy.sh            # main 최신으로 배포 (/health 확인까지)
./deploy/deploy.sh <커밋>      # 되돌리기
```

- `deploy/`: `ec2-setup.sh`(처음 설치), `deploy.sh`(배포·되돌리기), `health-check.sh`(cron, 3회 연속 실패 시 메일), CloudFront 함수, IAM 정책 견본
- DB는 RDS, 파일은 S3(EC2 IAM Role). 워커는 이미지가 준비되면 `--profile workers`를 붙여 함께 띄웁니다
- GitHub Actions(`.github/workflows/ci.yml`)가 develop·main으로 가는 PR과 develop push에서 테스트와 명세 검사를 돌립니다

## 브랜치와 커밋 규칙

```
feature/<단계> ──PR──▶ develop ──PR──▶ main
```

- `main`: 배포 기준. 마일스톤 시점에 `develop`에서 PR로만 합칩니다
- `develop`: 개발 기준. 작업은 `develop`에서 `feature/<단계>` 브랜치를 만들어 PR로 합칩니다
- `main`·`develop`에 직접 커밋하지 않습니다
- 커밋은 중요 기능 단위로 묶어 작업하면서 쌓아 갑니다 (작업 끝에 한 번에 몰아서 올리지 않기)
- 커밋 메시지: `feat(auth): 로그인·토큰 재발급 API` 형식 (`feat`, `fix`, `refactor`, `test`, `docs`, `chore`)

## 명세 검사

API 명세와 ERD 문서 자체의 일관성을 검사합니다 (Spring 빌드와 무관).

처음 한 번:

```
npm install
python3 -m venv .venv
source .venv/bin/activate
pip install pyyaml
```

검사할 때 (새 터미널이면 `source .venv/bin/activate` 먼저):

```
npm run api:check
```

> macOS(Homebrew Python)에서는 `pip` 명령이 없고(`pip3`만 있음), `pip3 install`도 시스템 Python 보호(`externally-managed-environment`) 때문에 막힙니다. 그래서 프로젝트 안에 가상환경(`.venv`)을 만들어 설치합니다.

## 명세 사본 (Notion·ERDCloud)

원본은 저장소의 `openapi.yaml`·`endpoints.yaml`·`days_eye_erd.dbml`입니다. Notion과 ERDCloud는 보기용 사본이라 직접 고치지 않습니다.

| 명령 | 만드는 것 | 쓰는 곳 |
| --- | --- | --- |
| `npm run api:notion` | `docs/api/notion/` (API별 md, 표 CSV), `docs/api/ALL_APIS.md` | Notion API 데이터베이스 |
| `npm run erd:sql` | `docs/erd/days_eye_erd_erdcloud.sql` | ERDCloud 가져오기 |
| `npm run api:notion-diff` | Notion에서 고칠 행 목록 (화면 출력) | Notion을 "Markdown & CSV, 하위 페이지 포함"으로 내보내 `api_notion/`에 푼 뒤 실행 |

명세를 바꾸면 위 생성물도 다시 만들어 같은 PR에 커밋합니다. `api:check`는 ERDCloud SQL이 dbml과 다르면 실패합니다. `api_notion/`은 커밋하지 않습니다(`.gitignore`).
