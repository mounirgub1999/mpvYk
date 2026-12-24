package live.mehiz.mpvkt.ui.home;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;

/** الوصول إلى مجلد اختاره المستخدم (SAF) وإدارته دون صلاحيات تخزين. */
public final class FileRepository {

  public static final class FileItem {
    public final Uri uri;
    public final String documentId;
    public final String name;
    public final boolean isDirectory;

    FileItem(Uri uri, String documentId, String name, boolean isDirectory) {
      this.uri = uri;
      this.documentId = documentId;
      this.name = name;
      this.isDirectory = isDirectory;
    }
  }

  private final ContentResolver resolver;

  public FileRepository(Context context) {
    this.resolver = context.getApplicationContext().getContentResolver();
  }

  public String rootId(Uri treeUri) {
    return DocumentsContract.getTreeDocumentId(treeUri);
  }

  /** المجلدات أولاً ثم الملفات. استدعها خارج الخيط الرئيسي. */
  public List<FileItem> list(Uri treeUri, String folderId) {
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId);
    String[] columns = {
      Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
    };
    List<FileItem> items = new ArrayList<>();
    try (Cursor cursor = resolver.query(children, columns, null, null, null)) {
      if (cursor == null) return items;
      while (cursor.moveToNext()) {
        String id = cursor.getString(0);
        String name = cursor.getString(1);
        boolean isDirectory = Document.MIME_TYPE_DIR.equals(cursor.getString(2));
        Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
        items.add(new FileItem(uri, id, name == null ? id : name, isDirectory));
      }
    }
    items.sort((a, b) -> a.isDirectory != b.isDirectory
      ? (a.isDirectory ? -1 : 1)
      : a.name.compareToIgnoreCase(b.name));
    return items;
  }

  public boolean createFolder(Uri treeUri, String parentId, String name) {
    Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId);
    try {
      return DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, name) != null;
    } catch (FileNotFoundException | RuntimeException e) {
      return false;
    }
  }

  public boolean rename(FileItem item, String newName) {
    try {
      DocumentsContract.renameDocument(resolver, item.uri, newName);
      return true;
    } catch (FileNotFoundException | RuntimeException e) {
      return false;
    }
  }

  public boolean delete(FileItem item) {
    try {
      return DocumentsContract.deleteDocument(resolver, item.uri);
    } catch (FileNotFoundException | RuntimeException e) {
      return false;
    }
  }
}
