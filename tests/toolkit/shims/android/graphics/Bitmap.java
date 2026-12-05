package android.graphics;

import java.io.IOException;
import java.io.OutputStream;

public class Bitmap {
    public enum CompressFormat { JPEG, PNG }

    private final byte[] encodedBytes;

    public Bitmap(byte[] encodedBytes) {
        this.encodedBytes = encodedBytes;
    }

    public boolean compress(CompressFormat format, int quality, OutputStream stream) {
        try {
            stream.write(encodedBytes);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
