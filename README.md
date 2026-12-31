# 프런트야구

https://fronttime.kkhkkh-20.workers.dev/ 웹뷰 앱입니다.

## 기능 (v1.02)
- 앱 안 웹뷰: 프런트야구 사이트(와 하위 도메인) 링크는 앱에서, 다른 사이트·mailto·tel 링크는 외부 앱에서 엽니다
- `target="_blank"`·`window.open` 새 창 링크도 같은 규칙으로 열립니다
- 상단 로딩 진행 막대
- **당겨서 내리기(pull-down) 제스처 없음**: v1.02에서 당겨서 새로고침(SwipeRefreshLayout)을 제거 — 당겨서 내릴 때 화면이 초기 상태로 되돌아가던 문제 해결
- 연결 실패·HTTP 오류(4xx/5xx) 시 안내 화면과 **다시 시도** 버튼
- 파일 링크는 브라우저로 넘김
- Android 15(타깃 35) edge-to-edge: 상태바·내비게이션 바·키보드 영역을 피해 그립니다
- 뒤로 가기: 웹 페이지 이력 → 없으면 앱 종료
- 앱 내 업데이트: GitHub Releases에서 새 APK 확인 → 진행률 표시 다운로드 → 설치 화면
  (설치 권한이 없으면 설정 화면으로 안내하고 돌아오면 이어서 받음)

## 빌드
`.github/workflows/android.yml` — `gradle testDebugUnitTest` → `gradle assembleDebug` → 아티팩트·Release.
