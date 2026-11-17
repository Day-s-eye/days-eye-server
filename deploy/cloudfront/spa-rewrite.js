// CloudFront Function (런타임 cloudfront-js-2.0, 이벤트: viewer request)
// 기본 동작(/*, S3 웹 버킷)에만 연결한다. /api/* 동작에는 연결하지 않는다.
// 확장자가 없는 경로(/projects/3 같은 React 화면 주소)는 /index.html로 바꿔 React가 화면을 고르게 한다.
// 사용자 지정 오류 응답(403/404 → index.html)을 쓰지 않는 이유: 배포 전체에 걸려 API의 403·404 JSON까지 HTML로 바뀜
function handler(event) {
    var request = event.request;
    var uri = request.uri;
    var lastSegment = uri.substring(uri.lastIndexOf('/') + 1);
    if (lastSegment.indexOf('.') === -1) {
        request.uri = '/index.html';
    }
    return request;
}
