# External references consulted

## SnapTube's public claims

- SnapTube's own product page says the app can detect downloadable resources on web pages, extract video/audio, offer resolution options, and perform background downloads. It does not publish the exact client architecture or source-level implementation. Source: https://www.snaptube.io/snaptube-download/
- The homepage makes broad platform and quality claims; treat those as vendor claims, not independent verification. Source: https://www.snaptube.io/

## Android browser/download primitives

- Android WebView's `DownloadListener.onDownloadStart` provides the host app a URL, user agent, content disposition, MIME type, and reported length when WebView says a file should be downloaded. This is a generic platform capability, not proof that SnapTube uses it. Source: https://developer.android.com/reference/android/webkit/DownloadListener
- Android `DownloadManager.Request` supports HTTP(S) URI downloads, request headers, network-type restrictions, and destination configuration. This is a suitable generic route for ordinary direct files. Source: https://developer.android.com/reference/android/app/DownloadManager.Request
- yt-dlp is an open source example of a generic extractor architecture: site extractors, format selection, audio/video post-processing, and FFmpeg merging; no evidence found that SnapTube itself embeds yt-dlp. Source: https://github.com/yt-dlp/yt-dlp

## Historical security reporting

- TechCrunch reported in October 2019 on Upstream's allegations that a third-party Mango SDK included in a then-current SnapTube build engaged in invisible ad clicks/unauthorized premium transactions. The article also quoted SnapTube saying it ended its relationship with Mango and that affected versions were no longer distributed through its official channels. This is historical reporting and does not establish current-version behavior. Source: https://techcrunch.com/2019/10/17/snaptube-invisible-ads-ad-fraud-charging-premium/
