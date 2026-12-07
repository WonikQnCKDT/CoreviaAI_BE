# 02. 관리자 — 외부 사용자 계정 (API)

> 기준: SCRUM-183 / FR-ADM-11 / 요구사항 명세 3.1~3.3 / ERD 01·02

## 계약

기존 사용자 등록 API에 외부 계정 필드를 추가한다. 내부 계정은 필드를 생략하거나 `accountType: "INTERNAL"`로 보낸다.

```json
{
  "loginId": "partner.user",
  "name": "협력사 사용자",
  "systemRole": "USER",
  "departmentId": 12,
  "jobTitle": "담당자",
  "accountType": "EXTERNAL",
  "externalExpiresOn": "2026-12-31",
  "externalProjectIds": [31, 44]
}
```

외부 계정은 `USER` 역할만 지정할 수 있고, 만료일과 하나 이상의 기존 프로젝트를 함께 지정해야 한다. 만료일은 한국 시간 기준 해당 날짜까지 유효하다. 내부 계정에 외부 만료일이나 프로젝트를 보내면 요청을 거부한다.

| Method | Path | 설명 |
| --- | --- | --- |
| POST | `/api/admin/users` | 내부 또는 외부 사용자 등록 |
| PATCH | `/api/admin/users/{userId}/external-account` | 계정 유형, 만료일, 접근 프로젝트 전체 교체 |
| GET | `/api/admin/projects/options` | 외부 계정 허용 범위 선택용 프로젝트 ID·코드·이름 목록(커서 페이지) |

목록·상세·등록·수정 응답에는 `accountType`, `externalExpiresOn`, `externalProjectIds`를 포함한다. 수정 요청은 아래처럼 전체 교체한다.

```json
{
  "accountType": "EXTERNAL",
  "externalExpiresOn": "2026-12-31",
  "externalProjectIds": [31, 44]
}
```

내부 계정으로 바꿀 때는 만료일을 `null`로, 프로젝트 목록을 빈 배열로 보낸다. 관리자 사용자 변경 이력에 계정 유형·만료일·프로젝트 ID 변경 전후를 기록한다.

## 접근과 만료

- 외부 사용자는 `external_account_projects`에 명시된 프로젝트만 목록에서 확인할 수 있다. 상세와 각 프로젝트 하위 API도 같은 프로젝트 접근 정책을 적용한다. 지정 밖 프로젝트는 존재 여부를 숨기는 기존 404 규칙을 따른다.
- 만료일 다음 날 한국 시간 00:00에 계정을 비활성화하고 활성 세션을 끊는다. 만료된 계정은 로그인 성공 처리 전에도 비활성 처리된다.
- 기본 시스템 역할·프로젝트 액터 권한은 기존 3.3 규칙을 따른다. 외부 사용자의 업무 권한을 별도로 늘리거나 협력사 경유 배정을 구현하지 않는다(FR-PRJ-12는 C).

## 검증

| 상태 코드 | 오류 코드 | 사유 |
| --- | --- | --- |
| `400` | `INVALID_EXTERNAL_ACCOUNT` | 만료일 또는 프로젝트가 없거나, 내부 계정에 외부 필드를 지정하거나, 외부 계정 역할이 `USER`가 아님 |
| `404` | `PROJECT_NOT_FOUND` | 지정 프로젝트가 없음 |
| `404` | `USER_NOT_FOUND` | 수정 대상 사용자가 없음 |
| `404` | `PROJECT_NOT_FOUND` | 외부 사용자에게 허용되지 않은 프로젝트 조회 |

