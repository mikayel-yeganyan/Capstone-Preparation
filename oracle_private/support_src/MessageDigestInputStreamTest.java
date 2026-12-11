// Minimal stand-in for Apache Commons IO's real
// org.apache.commons.io.input.MessageDigestInputStreamTest.
// ObservableInputStreamTest only calls its static generateRandomByteStream() helper
// for test-input generation (not part of any assertion), and the real class pulls in
// commons-codec which this project does not otherwise depend on. Reimplemented here
// verbatim from the real method body to avoid adding an unrelated dependency; this
// does not affect ground-truth correctness since it only produces random test bytes.
package org.apache.commons.io.input;

import java.util.Random;

class MessageDigestInputStreamTest {
    static byte[] generateRandomByteStream(final int size) {
        final byte[] buffer = new byte[size];
        final Random rnd = new Random();
        rnd.nextBytes(buffer);
        return buffer;
    }
}
