package com.example.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

data class ImportedFolderFile(
  val name: String,
  val virtualPath: String,
  val bytes: ByteArray,
)

data class ImportedFolderResult(
  val folderName: String,
  val virtualRootPath: String,
  val totalFilesCopied: Int,
  val sharedLibsCount: Int,
  val files: List<ImportedFolderFile>,
)

/**
 * Recursively imports an entire directory tree selected via Android Storage Access Framework
 * (OpenDocumentTree) into the isolated RootFS without requesting broad storage permissions.
 */
object SafFolderImporter {

  private const val MAX_DEPTH = 8
  private const val MAX_FILES = 500
  private const val MAX_SINGLE_FILE_BYTES = 64 * 1024 * 1024L

  fun copyTreeToRootFs(
    context: Context,
    treeUri: Uri,
    rootFs: RootFsManager,
  ): ImportedFolderResult {
    val resolver = context.contentResolver
    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val rawFolderName =
      queryDisplayName(resolver, DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId))
        ?: rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "imported_app" }
    val safeFolderName = sanitizeSegment(rawFolderName)
    val baseVirtualPath = "/home/user/apps/$safeFolderName"

    val copiedFiles = mutableListOf<ImportedFolderFile>()
    var sharedLibs = 0

    fun walkDocumentDir(docId: String, currentVirtualDir: String, depth: Int) {
      if (depth > MAX_DEPTH || copiedFiles.size >= MAX_FILES) return
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
      val projection =
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE,
          DocumentsContract.Document.COLUMN_SIZE,
        )
      resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

        while (cursor.moveToNext() && copiedFiles.size < MAX_FILES) {
          val childId = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
          val rawName = if (nameIdx >= 0) cursor.getString(nameIdx) ?: continue else continue
          val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
          val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L

          val safeName = sanitizeSegment(rawName)
          val childVirtualPath = "$currentVirtualDir/$safeName"

          if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
            File(rootFs.rootDir, childVirtualPath.trimStart('/')).mkdirs()
            walkDocumentDir(childId, childVirtualPath, depth + 1)
          } else if (size in 0..MAX_SINGLE_FILE_BYTES) {
            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
            val bytes = resolver.openInputStream(fileUri)?.use { it.readBytes() } ?: continue
            rootFs.writeBinaryFile(childVirtualPath, bytes)
            if (safeName.endsWith(".so", ignoreCase = true) || safeName.contains(".so.")) {
              sharedLibs++
            }
            copiedFiles.add(
              ImportedFolderFile(
                name = safeName,
                virtualPath = childVirtualPath,
                bytes = bytes,
              )
            )
          }
        }
      }
    }

    File(rootFs.rootDir, baseVirtualPath.trimStart('/')).mkdirs()
    walkDocumentDir(rootDocId, baseVirtualPath, 0)

    return ImportedFolderResult(
      folderName = safeFolderName,
      virtualRootPath = baseVirtualPath,
      totalFilesCopied = copiedFiles.size,
      sharedLibsCount = sharedLibs,
      files = copiedFiles,
    )
  }

  private fun queryDisplayName(resolver: ContentResolver, docUri: Uri): String? {
    return resolver
      .query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
      ?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
  }

  private fun sanitizeSegment(name: String): String =
    name.replace(Regex("[/\\\\]"), "_").replace("..", "_").ifBlank { "item" }
}
