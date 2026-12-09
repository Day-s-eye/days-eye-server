| Name | Method | URL Patterns | Auth | 웹/앱 | Description | 그룹 | 요구사항 | 작성 | 검토 | 구현 | 비고 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| signup | POST | /api/v1/auth/signup | NONE | APP | 아이디 회원가입 (승인 대기 상태) | 인증 | SVR-002, APP-002 | Yes | No | No |  |
| socialSignup | POST | /api/v1/auth/signup/social | NONE | APP, WEB | 소셜 첫 가입 완료 (약관 동의·이름 입력) | 인증 | SVR-002 | Yes | No | No |  |
| login | POST | /api/v1/auth/login | NONE | APP, WEB | 아이디 로그인 | 인증 | SVR-001, APP-001, WEB-001 | Yes | No | No |  |
| socialLogin | POST | /api/v1/auth/social/{provider} | NONE | APP, WEB | 구글·애플 로그인 (기존 회원은 토큰, 처음이면 가입 토큰) | 인증 | SVR-001, APP-001, WEB-001 | Yes | No | No |  |
| appleSignInCallback | POST | /api/v1/auth/apple/callback | NONE | APP | Android 애플 로그인 결과를 앱으로 전달 (애플이 호출, 303) | 인증 | SVR-001 | Yes | No | No |  |
| refreshToken | POST | /api/v1/auth/refresh | NONE | APP, WEB | 액세스 토큰 재발급 | 인증 | SVR-004, WEB-001 | Yes | No | No |  |
| logout | POST | /api/v1/auth/logout | NONE | APP, WEB | 로그아웃 (리프레시 토큰 폐기) | 인증 | SVR-004, APP-009, WEB-002 | Yes | No | No |  |
| sendEmailCode | POST | /api/v1/auth/email-codes | NONE | APP | 계정 복구 인증 코드 메일 발송 | 인증 | SVR-003, SVR-017, APP-003 | Yes | No | No |  |
| findLoginId | POST | /api/v1/auth/find-id | NONE | APP | 아이디 찾기 (메일로 안내) | 인증 | SVR-003, APP-003 | Yes | No | No |  |
| resetPassword | POST | /api/v1/auth/reset-password | NONE | APP | 비밀번호 재설정 | 인증 | SVR-003, APP-003 | Yes | No | No |  |
| getMe | GET | /api/v1/users/me | LOGIN | APP, WEB | 내 정보·승인 상태 조회 | 사용자 | SVR-001, APP-009, WEB-001 | Yes | No | No |  |
| updateMe | PATCH | /api/v1/users/me | APPROVED | APP, WEB | 내 이름 수정 | 사용자 | SVR-001 | Yes | No | No |  |
| changePassword | PUT | /api/v1/users/me/password | LOGIN | APP, WEB | 비밀번호 변경 (모든 기기 로그아웃) | 사용자 | SVR-004, APP-009 | Yes | No | No |  |
| withdraw | DELETE | /api/v1/users/me | LOGIN | APP, WEB | 회원 탈퇴 (비밀번호 또는 소셜 ID 토큰으로 본인 확인, 진행 중 책 삭제·완료 책 보존, 계정 익명화) | 사용자 | SVR-001 | Yes | No | No |  |
| listProjects | GET | /api/v1/projects | PRODUCER, ADMIN | APP, WEB | 목록 (검색·정렬·책 수) | 프로젝트 | SVR-006, APP-004, WEB-003 | Yes | No | No |  |
| createProject | POST | /api/v1/projects | PRODUCER | APP, WEB | 생성 (책 없이 시작) | 프로젝트 | SVR-006, APP-004, WEB-007 | Yes | No | No |  |
| getProject | GET | /api/v1/projects/{projectId} | PRODUCER, ADMIN | APP, WEB | 상세 (책 목록·권별 상태·진행률) | 프로젝트 | SVR-006, APP-004, WEB-004 | Yes | No | No |  |
| updateProject | PATCH | /api/v1/projects/{projectId} | PRODUCER | APP, WEB | 프로젝트 이름 수정 | 프로젝트 | SVR-006, APP-004, WEB-005 | Yes | No | No |  |
| deleteProject | DELETE | /api/v1/projects/{projectId} | PRODUCER, ADMIN | APP, WEB | 프로젝트 삭제 (안의 책 전부, 완료 책이 있으면 관리자만) | 프로젝트 | SVR-006, WEB-008 | Yes | No | No |  |
| createBook | POST | /api/v1/projects/{projectId}/books | PRODUCER | APP, WEB | 책 추가 (촬영 중 상태로 시작) | 책 | SVR-006, APP-004, WEB-007 | Yes | No | No |  |
| listBooks | GET | /api/v1/projects/{projectId}/books | PRODUCER, ADMIN | APP, WEB | 책 목록 (권별 상태·진행률) | 책 | SVR-006, APP-004, WEB-003 | Yes | No | No |  |
| getBook | GET | /api/v1/books/{bookId} | PRODUCER, ADMIN | APP, WEB | 책 상세 (상태별 페이지 수, 진행 중 작업, 최신 산출물) | 책 | SVR-006, APP-004, WEB-004 | Yes | No | No |  |
| updateBook | PATCH | /api/v1/books/{bookId} | PRODUCER | APP, WEB | 도서 정보 수정 | 책 | SVR-006, APP-004, WEB-005 | Yes | No | No |  |
| deleteBook | DELETE | /api/v1/books/{bookId} | PRODUCER, ADMIN | APP, WEB | 책 삭제 (삭제 표시 방식, 완료 도서는 관리자만) | 책 | SVR-006, WEB-008 | Yes | No | No |  |
| uploadBookCover | PUT | /api/v1/books/{bookId}/cover | PRODUCER | WEB | 표지 이미지 업로드 | 책 | WEB-005 | Yes | No | No |  |
| deleteBookCover | DELETE | /api/v1/books/{bookId}/cover | PRODUCER | WEB | 표지 이미지 삭제 (기본 표지로) | 책 | WEB-005 | Yes | No | No |  |
| moveBooks | POST | /api/v1/projects/{projectId}/books/move | PRODUCER | WEB | 책을 다른 프로젝트로 옮기기 (여러 권 한 번에, 전부 또는 하나도 안 옮김) | 책 | SVR-006, WEB-003 | Yes | No | No |  |
| uploadPage | POST | /api/v1/books/{bookId}/pages | PRODUCER | APP | 사진 업로드 → 페이지 생성·OCR 작업 등록 | 페이지 | SVR-007, SVR-018, APP-005 | Yes | No | No |  |
| listPages | GET | /api/v1/books/{bookId}/pages | PRODUCER, ADMIN | APP, WEB | 페이지 목록 (상태 필터, 재촬영 목록, 변경분 조회) | 페이지 | SVR-008, SVR-010, APP-006, WEB-009 | Yes | No | No |  |
| getPage | GET | /api/v1/pages/{pageId} | PRODUCER, ADMIN | APP, WEB | 페이지 상세 (원본 URL, OCR·교열·최신 텍스트, 처리 상태) | 페이지 | SVR-009, APP-007, WEB-009, WEB-010, WEB-011 | Yes | No | No |  |
| replacePageImage | PUT | /api/v1/pages/{pageId}/image | PRODUCER | APP | 재촬영 (사진 교체 → OCR 재등록) | 페이지 | SVR-010, SVR-018, APP-008 | Yes | No | No |  |
| deletePage | DELETE | /api/v1/pages/{pageId} | PRODUCER | APP | 사진 삭제 (실제 삭제, 뒤 순번 당김, 촬영 단계만) | 페이지 | SVR-010, APP-007 | Yes | No | No |  |
| movePage | POST | /api/v1/pages/{pageId}/move | PRODUCER | APP | 사진을 다른 책 맨 뒤로 옮기기 (원래 책 순번 당김, 촬영 단계만) | 페이지 | SVR-010, APP-007 | Yes | No | No |  |
| reviewPage | POST | /api/v1/pages/{pageId}/review | PRODUCER | WEB | O / X(사진) / X(글자) 판정 | 검수 | SVR-011, WEB-011 | Yes | No | No |  |
| correctPageText | POST | /api/v1/pages/{pageId}/texts | PRODUCER | WEB | 텍스트 정정 (새 버전, 버전 충돌 검사) | 검수 | SVR-012, WEB-011 | Yes | No | No |  |
| listPageTexts | GET | /api/v1/pages/{pageId}/texts | PRODUCER, ADMIN | WEB | 텍스트 버전 이력 | 검수 | SVR-012, WEB-011 | Yes | No | No |  |
| completeVerification | POST | /api/v1/books/{bookId}/verify-complete | PRODUCER | WEB | 검증 완료 → 메타데이터 작업 등록 | 제작 | SVR-013, SVR-018, WEB-012 | Yes | No | No |  |
| getMetadata | GET | /api/v1/books/{bookId}/metadata | PRODUCER, ADMIN | WEB | 최신 DAISY 구조 (블록 json) | 제작 | SVR-014, WEB-009, WEB-012, WEB-013 | Yes | No | No |  |
| updateMetadata | PUT | /api/v1/books/{bookId}/metadata | PRODUCER | WEB | DAISY 구조 수정 (새 버전, 버전 충돌 검사) | 제작 | SVR-014, WEB-012 | Yes | No | No |  |
| reviewPageStructure | POST | /api/v1/pages/{pageId}/structure-review | PRODUCER | WEB | 쪽 구조 확인·확인 해제 (구조 검수, 구조가 바뀐 쪽은 자동 해제) | 제작 | SVR-014, WEB-012 | Yes | No | No |  |
| listStructureReviews | GET | /api/v1/books/{bookId}/structure-reviews | PRODUCER, ADMIN | WEB | 책 전체 쪽의 구조 확인 조회 | 제작 | SVR-014, WEB-012 | Yes | No | No |  |
| buildBook | POST | /api/v1/books/{bookId}/build | PRODUCER | WEB | HWP 변환 작업 등록 (실패 시 재요청) | 제작 | SVR-015, SVR-018, WEB-012 | Yes | No | No |  |
| approveBook | POST | /api/v1/books/{bookId}/final-approve | PRODUCER | WEB | 최종 승인 → 완료 (주인) | 제작 | SVR-015, WEB-013 | Yes | No | No |  |
| returnToReview | POST | /api/v1/books/{bookId}/return | PRODUCER | WEB | 최종 확인에서 DAISY 검수로 복귀 (주인) | 제작 | WEB-013 | Yes | No | No |  |
| reopenBook | POST | /api/v1/books/{bookId}/reopen | PRODUCER | WEB | 완료한 책 다시 열기 → 구조 검수 (주인, 예전 파일·승인 기록 보존) | 제작 | SVR-015, WEB-013 | Yes | No | No |  |
| exportBook | GET | /api/v1/books/{bookId}/export | PRODUCER, ADMIN | WEB | 완성 파일 다운로드 URL + 다운로드 기록 | 제작 | SVR-016, WEB-006 | Yes | No | No |  |
| searchCatalogBooks | GET | /api/v1/catalog/books | PRODUCER, ADMIN | APP, WEB | 도서 정보 검색 (국립중앙도서관 ISBN 서지정보, 제목·ISBN) | 도서 검색 | SVR-006, APP-004, WEB-007 | Yes | No | No |  |
| getCatalogBook | GET | /api/v1/catalog/books/{isbn} | PRODUCER, ADMIN | APP, WEB | 도서 정보 상세 (ISBN 한 권, 목차 포함) | 도서 검색 | SVR-006, APP-004, WEB-007 | Yes | No | No |  |
| searchCatalogAlternatives | GET | /api/v1/catalog/alternatives | PRODUCER, ADMIN | APP, WEB | 이미 있는 점자·대체자료 찾기 (중복 제작 경고) | 도서 검색 | SVR-006, APP-004, WEB-007 | Yes | No | No |  |
| healthCheck | GET | /api/v1/health | NONE | APP, WEB | 서버 상태 확인 (배포·모니터링용) | 공통 | INF-001, INF-004 | Yes | No | No |  |
| listUsersForApproval | GET | /api/v1/admin/users | ADMIN | WEB | 사용자 목록 (승인 상태·역할 필터) | 관리자 | SVR-005, WEB-014 | Yes | No | No |  |
| approveUser | POST | /api/v1/admin/users/{userId}/approve | ADMIN | WEB | 가입 승인 (역할·소속 지정, 결과 메일) | 관리자 | SVR-005, SVR-017, WEB-014 | Yes | No | No |  |
| rejectUser | POST | /api/v1/admin/users/{userId}/reject | ADMIN | WEB | 가입 반려 (사유, 결과 메일) | 관리자 | SVR-005, SVR-017, WEB-014 | Yes | No | No |  |
| revokeUserApproval | POST | /api/v1/admin/users/{userId}/revoke | ADMIN | WEB | 승인 해제 (승인 대기로 되돌림, 토큰 폐기) | 관리자 | SVR-005 | Yes | No | No |  |
| changeUserRole | PUT | /api/v1/admin/users/{userId}/role | ADMIN | WEB | 역할 변경 (관리자 지정·해제, 마지막 관리자 보호) | 관리자 | SVR-005 | Yes | No | No |  |
| listJobs | GET | /api/v1/admin/jobs | ADMIN | WEB | 작업 목록 (실패 필터, 시도 이력) | 관리자 | SVR-020, INF-004, WEB-015 | Yes | No | No |  |
| retryJob | POST | /api/v1/admin/jobs/{jobId}/retry | ADMIN | WEB | 실패 작업 재처리 | 관리자 | SVR-020, WEB-015 | Yes | No | No |  |
| getAdminStats | GET | /api/v1/admin/stats | ADMIN | WEB | 전체 현황 (사용자·책·작업 수) | 관리자 | 3.3.2, WEB-016 | Yes | No | No |  |
