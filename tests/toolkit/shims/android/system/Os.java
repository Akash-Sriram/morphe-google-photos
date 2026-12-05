package android.system;

import java.io.FileDescriptor;

public final class Os {
    public static FileDescriptor open(String path, int flags, int mode) throws ErrnoException {
        throw new ErrnoException("Os.open stub", OsConstants.EEXIST);
    }
}
