package dev.anyplay.webview

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Own the picker grant for this visit only. Never register a library root. */
class TemporaryFolderActivity : Activity() {
    private var library: VideoLibrary? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) { finish(); return }
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (getSharedPreferences("library", 0).getBoolean("pickerAtRoot", false)) {
            picker.putExtra(
                android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:"),
            )
        }
        startActivityForResult(picker, 1)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        val tree = data?.data
        if (resultCode != RESULT_OK || tree == null || !android.provider.DocumentsContract.isTreeUri(tree)) {
            finish()
            return
        }
        val palette = Appearance(this)
        val background = palette.color(R.color.app_background)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(background))
        window.statusBarColor = background
        window.navigationBarColor = background
        val page = VideoLibrary(this,palette,temporary=tree) {}
        library = page
        page.setBackgroundColor(background)
        page.fitsSystemWindows = true
        setContentView(page)
        page.refresh()
    }

    @Deprecated("Platform back dispatch")
    override fun onBackPressed() {
        if (library?.up() != true) finish()
    }

    override fun onDestroy() {
        library?.dispose()
        super.onDestroy()
    }
}
