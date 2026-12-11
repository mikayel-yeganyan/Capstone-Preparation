package org.apache.commons.io;

import java.io.InputStream;

/**
 * Witness for panel pair P10 (M03 IOUtils, deepseek).
 * Checks whether a nested ScratchBytes.get() made from inside input.read() during IOUtils.skip(InputStream, long)
 * receives the very array that skip() is reading into.
 * Prints ALIASED=false on V1 (scratch held for the whole skip) and ALIASED=true if the guard was released early.
 */
public class SkipScratchReentrancyWitness {

    public static void main(final String[] args) throws Exception {
        final boolean[] aliased = {false};
        final int[] calls = {0};
        final InputStream in = new InputStream() {
            private int remaining = 100;

            @Override
            public int read() {
                return remaining-- > 0 ? 1 : -1;
            }

            @Override
            public int read(final byte[] b, final int off, final int len) {
                calls[0]++;
                try (IOUtils.ScratchBytes nested = IOUtils.ScratchBytes.get()) {
                    final byte[] nestedArray = nested.array();
                    if (nestedArray == b) {
                        aliased[0] = true;
                    }
                }
                if (remaining <= 0) {
                    return -1;
                }
                final int n = Math.min(len, remaining);
                remaining -= n;
                return n;
            }
        };
        final long skipped = IOUtils.skip(in, 100);
        System.out.println("SKIPPED=" + skipped + " READ_CALLS=" + calls[0] + " ALIASED=" + aliased[0]);
    }
}
