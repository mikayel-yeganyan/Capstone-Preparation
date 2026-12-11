/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.commons.lang3.text;

import java.io.Reader;

/**
 * Allows a {@link StrBuilder} to operate as a {@link Reader}.
 * <p>
 * Extracted from {@link StrBuilder} as a standalone, package-private view class so that
 * {@link StrBuilder} itself is not also acting as a reader, tokenizer and writer implementation.
 * The behavior is unchanged from the original inner-class implementation.
 * </p>
 */
final class StrBuilderReader extends Reader {

    /** The builder being read from. */
    private final StrBuilder sb;

    /** The current stream position. */
    private int pos;

    /** The last mark position. */
    private int mark;

    /**
     * Creates a new reader over the given builder.
     *
     * @param sb the builder to read from.
     */
    StrBuilderReader(final StrBuilder sb) {
        this.sb = sb;
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        // do nothing
    }

    /** {@inheritDoc} */
    @Override
    public void mark(final int readAheadLimit) {
        mark = pos;
    }

    /** {@inheritDoc} */
    @Override
    public boolean markSupported() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    public int read() {
        if (!ready()) {
            return -1;
        }
        return sb.charAt(pos++);
    }

    /** {@inheritDoc} */
    @Override
    public int read(final char[] b, final int off, int len) {
        if (off < 0 || len < 0 || off > b.length ||
                off + len > b.length || off + len < 0) {
            throw new IndexOutOfBoundsException();
        }
        if (len == 0) {
            return 0;
        }
        if (pos >= sb.size()) {
            return -1;
        }
        if (pos + len > sb.size()) {
            len = sb.size() - pos;
        }
        sb.getChars(pos, pos + len, b, off);
        pos += len;
        return len;
    }

    /** {@inheritDoc} */
    @Override
    public boolean ready() {
        return pos < sb.size();
    }

    /** {@inheritDoc} */
    @Override
    public void reset() {
        pos = mark;
    }

    /** {@inheritDoc} */
    @Override
    public long skip(long n) {
        if (pos + n > sb.size()) {
            n = sb.size() - pos;
        }
        if (n < 0) {
            return 0;
        }
        pos = Math.addExact(pos, Math.toIntExact(n));
        return n;
    }
}
