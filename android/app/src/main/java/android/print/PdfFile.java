package android.print;

import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;

import java.io.File;

/** Writes what a web view would print into a PDF file, through the web view's own print adapter: real text, right page breaks. */
public final class PdfFile {
    public interface Done { void pdf(File file); }

    private PdfFile() { }

    public static void write(final PrintDocumentAdapter from, final PrintAttributes how, final File to, final Done done) {
        from.onStart();
        from.onLayout(null, how, new CancellationSignal(), new PrintDocumentAdapter.LayoutResultCallback() {
            @Override public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
                final ParcelFileDescriptor f;
                try {
                    f = ParcelFileDescriptor.open(to, ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
                } catch (Exception e) { end(null); return; }
                from.onWrite(new PageRange[]{PageRange.ALL_PAGES}, f, new CancellationSignal(), new PrintDocumentAdapter.WriteResultCallback() {
                    @Override public void onWriteFinished(PageRange[] pages) { close(f); end(pages.length > 0 ? to : null); }
                    @Override public void onWriteFailed(CharSequence error) { close(f); end(null); }
                    @Override public void onWriteCancelled() { close(f); end(null); }
                });
            }
            @Override public void onLayoutFailed(CharSequence error) { end(null); }
            @Override public void onLayoutCancelled() { end(null); }
            private void end(File file) { from.onFinish(); done.pdf(file); }
        }, new Bundle());
    }

    private static void close(ParcelFileDescriptor f) { try { f.close(); } catch (Exception ignored) { } }
}
