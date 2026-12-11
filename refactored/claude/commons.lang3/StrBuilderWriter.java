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

import java.io.Writer;

/**
 * Allows a {@link StrBuilder} to operate as a {@link Writer}.
 * <p>
 * Extracted from {@link StrBuilder} as a standalone, package-private view class so that
 * {@link StrBuilder} itself is not also acting as a reader, tokenizer and writer implementation.
 * The behavior is unchanged from the original inner-class implementation.
 * </p>
 */
final class StrBuilderWriter extends Writer {

    /** The builder being written to. */
    private final StrBuilder sb;

    /**
     * Creates a new writer over the given builder.
     *
     * @param sb the builder to write to.
     */
    StrBuilderWriter(final StrBuilder sb) {
        this.sb = sb;
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        // do nothing
    }

    /** {@inheritDoc} */
    @Override
    public void flush() {
        // do nothing
    }

    /** {@inheritDoc} */
    @Override
    public void write(final char[] cbuf) {
        sb.append(cbuf);
    }

    /** {@inheritDoc} */
    @Override
    public void write(final char[] cbuf, final int off, final int len) {
        sb.append(cbuf, off, len);
    }

    /** {@inheritDoc} */
    @Override
    public void write(final int c) {
        sb.append((char) c);
    }

    /** {@inheritDoc} */
    @Override
    public void write(final String str) {
        sb.append(str);
    }

    /** {@inheritDoc} */
    @Override
    public void write(final String str, final int off, final int len) {
        sb.append(str, off, len);
    }
}
