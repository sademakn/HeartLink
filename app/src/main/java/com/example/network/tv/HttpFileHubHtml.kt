package com.example.network.tv

import com.example.network.share.HostedLanFile
import com.example.network.share.LanFileShareManager
import java.net.URLEncoder

object HttpFileHubHtml {

    fun buildFileHubHtml(
        hostName: String,
        files: List<HostedLanFile>,
        token: String,
        httpsPort: Int = LanTlsProxy.DEFAULT_HTTPS_PORT
    ): String {
        val safeHost = escapeHtml(hostName)
        val encodedToken = URLEncoder.encode(token, "UTF-8")
        val callHref = "/call?token=$encodedToken"
        val babyHref = "/baby?token=$encodedToken"

        val itemsHtml = if (files.isEmpty()) {
            """
            <div class="empty-card">
              <div style="font-size:32px;margin-bottom:8px;">📁</div>
              <div style="font-weight:700;font-size:16px;margin-bottom:6px;">No files hosted right now</div>
              <div style="color:var(--muted);font-size:13px;">Ask <b>$safeHost</b> to tap <b>Wi-Fi File Server → Add Files / Add Folder</b> inside HearthLink. Refresh this page once added.</div>
            </div>
            """.trimIndent()
        } else {
            files.joinToString("\n") { file ->
                val safeName = escapeHtml(file.displayName)
                val safeMime = escapeHtml(file.mimeType)
                val sizeLabel = escapeHtml(LanFileShareManager.formatByteSize(file.sizeBytes))
                val fileUrl = "${file.buildPath()}?token=$encodedToken"
                val dlUrl = "$fileUrl&download=1"
                val icon = when {
                    file.mimeType.startsWith("video/") -> "🎬"
                    file.mimeType.startsWith("audio/") -> "🎵"
                    file.mimeType.startsWith("image/") -> "🖼️"
                    file.mimeType.contains("pdf") -> "📕"
                    file.mimeType.contains("android.package") -> "📦"
                    file.mimeType.contains("zip") -> "🗜️"
                    else -> "📄"
                }
                val isVideo = file.mimeType.startsWith("video/")
                val isAudio = file.mimeType.startsWith("audio/")
                val isImage = file.mimeType.startsWith("image/")
                val previewType = when {
                    isVideo -> "video"
                    isAudio -> "audio"
                    isImage -> "image"
                    else -> ""
                }
                val previewButton = if (previewType.isNotEmpty()) {
                    """<button class="btn-sage" onclick="togglePreview('${file.id}', '$previewType', '$fileUrl')">Stream / Preview</button>"""
                } else {
                    ""
                }

                """
                <div class="file-card">
                  <div class="file-row">
                    <div class="file-icon">$icon</div>
                    <div class="file-meta">
                      <div class="file-name">$safeName</div>
                      <div class="file-sub">$sizeLabel &bull; $safeMime &bull; ${file.downloadCount} downloads</div>
                    </div>
                  </div>
                  <div id="preview-${file.id}" class="preview-box hidden"></div>
                  <div class="file-actions">
                    <a class="btn-primary-link" href="$dlUrl">Download</a>
                    $previewButton
                    <button onclick="copyLink(this, '$fileUrl')">Copy Direct URL</button>
                  </div>
                </div>
                """.trimIndent()
            }
        }

        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>HearthLink Wi-Fi Files • $safeHost</title>
<style>
  :root {
    --bg: #0E1117;
    --card: #171B23;
    --border: #282F3D;
    --accent: #E58B58;
    --sage: #5AB8A8;
    --ink: #F2EFE9;
    --muted: #98A2B3;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: var(--bg);
    color: var(--ink);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    min-height: 100vh;
    padding: 18px;
    display: flex;
    flex-direction: column;
    align-items: center;
  }
  .wrap {
    width: 100%;
    max-width: 720px;
    display: flex;
    flex-direction: column;
    gap: 14px;
  }
  .hero {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 20px;
    padding: 20px;
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .badge {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    align-self: flex-start;
    padding: 5px 12px;
    border-radius: 999px;
    font-size: 12px;
    font-weight: 600;
    color: var(--sage);
    background: rgba(90, 184, 168, 0.12);
    border: 1px solid rgba(90, 184, 168, 0.32);
  }
  h1 { font-size: 22px; font-weight: 700; }
  .sub { font-size: 13px; color: var(--muted); line-height: 1.5; }
  .nav-pills {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 4px;
  }
  .pill-link, button, .btn-primary-link {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    text-decoration: none;
    border: none;
    border-radius: 12px;
    padding: 10px 14px;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
    color: var(--ink);
    background: #242A36;
  }
  .btn-primary-link { background: var(--accent); color: #190D05; }
  .btn-sage { background: var(--sage); color: #05211D; }
  .file-card {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 18px;
    padding: 16px;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .file-row { display: flex; align-items: center; gap: 12px; }
  .file-icon {
    width: 44px;
    height: 44px;
    border-radius: 12px;
    background: #202633;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 22px;
    flex-shrink: 0;
  }
  .file-meta { min-width: 0; flex: 1; }
  .file-name {
    font-size: 15px;
    font-weight: 600;
    word-break: break-word;
  }
  .file-sub {
    font-size: 12px;
    color: var(--muted);
    margin-top: 3px;
  }
  .file-actions { display: flex; flex-wrap: wrap; gap: 8px; }
  .preview-box video, .preview-box img {
    width: 100%;
    max-height: 360px;
    border-radius: 12px;
    background: #07090C;
    object-fit: contain;
  }
  .preview-box audio { width: 100%; }
  .empty-card {
    background: var(--card);
    border: 1px dashed var(--border);
    border-radius: 18px;
    padding: 28px 18px;
    text-align: center;
  }
  .hidden { display: none; }
</style>
</head>
<body>
  <div class="wrap">
    <div class="hero">
      <div class="badge">HTTP Range 206 &bull; Local Wi-Fi File Server</div>
      <h1>Shared Files from $safeHost</h1>
      <div class="sub">Zero-internet transfer across your home or building Wi-Fi (${files.size} files hosted). Stream movies with instant seeking or download at full router speed.</div>
      <div class="nav-pills">
        <button onclick="location.reload()">Refresh List</button>
        <a class="pill-link" href="#" onclick="location.href='https://'+location.hostname+':$httpsPort$callHref';return false;">Open Call Portal</a>
        <a class="pill-link" href="#" onclick="location.href='https://'+location.hostname+':$httpsPort$babyHref';return false;">Baby Monitor</a>
      </div>
    </div>
    $itemsHtml
  </div>
<script>
  function togglePreview(id, kind, url) {
    const box = document.getElementById('preview-' + id);
    if (!box) return;
    if (!box.classList.contains('hidden')) {
      box.innerHTML = '';
      box.classList.add('hidden');
      return;
    }
    box.classList.remove('hidden');
    if (kind === 'video') {
      box.innerHTML = '<video controls playsinline preload="metadata" src="' + url + '"></video>';
    } else if (kind === 'audio') {
      box.innerHTML = '<audio controls preload="metadata" src="' + url + '"></audio>';
    } else if (kind === 'image') {
      box.innerHTML = '<img src="' + url + '" alt="Shared image preview" />';
    }
  }

  function copyLink(btn, relUrl) {
    const abs = location.origin + relUrl;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(abs).then(() => {
        const old = btn.textContent;
        btn.textContent = 'Copied!';
        setTimeout(() => { btn.textContent = old; }, 1600);
      }).catch(() => prompt('Copy HTTP URL:', abs));
    } else {
      prompt('Copy HTTP URL:', abs);
    }
  }
</script>
</body>
</html>
        """.trimIndent()
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
