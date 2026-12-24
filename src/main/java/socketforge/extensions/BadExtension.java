package socketforge.extensions;

import java.io.IOException;

/** An extension the server can't use. The message says which file is wrong, and how. */
public final class BadExtension extends IOException {
    BadExtension(String message) { super(message); }
}
