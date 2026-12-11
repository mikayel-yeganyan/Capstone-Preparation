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
package org.apache.commons.io.input;

import static org.apache.commons.io.IOUtils.CR;
import static org.apache.commons.io.IOUtils.EOF;
import static org.apache.commons.io.IOUtils.LF;

import java.io.IOException;
import java.io.InputStream;

/**
 * A filtering input stream that ensures the content will have Windows line endings, CRLF.
 *
 * @since 2.5
 */
public class WindowsLineEndingInputStream extends AbstractLineEndingInputStream {

    /**
     * True when a bare LF was just read and replaced by CR, so the next call to {@link #read()} must emit the LF half
     * of the CRLF pair.
     */
    private boolean pendingLineFeed;

    /**
     * Constructs an input stream that filters another stream.
     *
     * @param in            The input stream to wrap.
     * @param lineFeedAtEos true to ensure that the stream ends with CRLF.
     */
    public WindowsLineEndingInputStream(final InputStream in, final boolean lineFeedAtEos) {
        super(in, lineFeedAtEos);
    }

    /**
     * Handles the end of stream condition.
     * <p>
     * When {@code lineFeedAtEos} is set, emits the missing parts of a trailing CRLF: first CR (unless the stream already
     * ended with CR or LF), then LF (unless the stream already ended with LF), and finally EOF.
     * </p>
     *
     * @return The next char to output to the stream.
     */
    private int handleEos() {
        if (!lineFeedAtEos) {
            return EOF;
        }
        if (!atSlashLf && !atSlashCr) {
            // Stream did not end with a line break: emit CR first.
            atSlashCr = true;
            return CR;
        }
        if (!atSlashLf) {
            // Stream ended with CR (original or emitted): emit the closing LF.
            atSlashCr = false;
            atSlashLf = true;
            return LF;
        }
        return EOF;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized int read() throws IOException {
        if (atEos) {
            return handleEos();
        }
        if (pendingLineFeed) {
            pendingLineFeed = false;
            return LF;
        }
        final boolean previousWasCr = atSlashCr;
        final int target = in.read();
        atEos = target == EOF;
        if (atEos) {
            return handleEos();
        }
        atSlashCr = target == CR;
        atSlashLf = target == LF;
        final boolean isBareLf = target == LF && !previousWasCr;
        if (isBareLf) {
            // Convert a lone LF to CRLF: emit CR now and LF on the next call.
            pendingLineFeed = true;
            return CR;
        }
        return target;
    }
}
