# 공개 공지 REST PoC

ssuMCP 소스의 `NoticeController`는 인증 없는 공개 조회용 `GET /api/notices`와 `GET /api/notices/categories`를 선언하고 있다. 운영 서버 주소는 공식 README에 표시된 `https://ssumcp.duckdns.org`를 사용한다.

GitHub Actions의 [Public notice REST PoC](../../.github/workflows/notices-rest-poc.yml)는 실시간 공개 운영 서버에 요청하여 아래 사항을 검증한다.

- 두 엔드포인트가 HTTP 2xx 및 JSON 응답을 반환하는가
- `ApiResponse.data`가 존재하고 `error`가 없는가
- `categories`가 배열인가
- 공지 목록에 `items`, `currentPage`, `totalPages`가 있는가
- 반환된 공지에 `title`과 원문 링크 `link`가 있는가

**주의:** 공개 서비스가 일시적으로 중단되거나 접속 제한을 걸면 CI는 실패할 수 있다. 성공하더라도 장기 가용성, 호출량 한도, 모든 공지 분류, 날짜/마감 정확성 및 학교 웹사이트의 이용 조건까지 검증한 것은 아니다.

계정, 비밀번호, API 토큰 및 개인 학사 정보를 사용하지 않는다. CI 로그에 공지 제목·원문 URL·원본 JSON을 남기지 않는다.
