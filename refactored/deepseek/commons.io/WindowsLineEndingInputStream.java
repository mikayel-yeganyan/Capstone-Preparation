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
 * <p>
 * Behavior:
 * </p>
 * <ul>
 *   <li>A bare {@code LF} is rewritten to {@code CRLF}.</li>
 *   <li>An existing {@code CRLF} is passed through unchanged.</li>
 *   <li>A bare {@code CR} is passed through unchanged.</li>
 *   <li>At end of stream, if {@code lineFeedAtEos} is {@code true} and the stream did not
 *       already end in {@code CR} or {@code CRLF}, a trailing {@code CRLF} is emitted.</li>
 * </ul>
 *
 * @since 2.5
 */
public class WindowsLineEndingInputStream extends AbstractLineEndingInputStream {

    /**
     * When {@code true}, the next call to {@link #read()} must return a deferred {@code LF}
     * that completes the {@code CRLF} pair begun on the previous call.
     */
    private boolean pendingLf;

    /**
     * Constructs an input stream that filters another stream.
     *
     * @param in                        The input stream to wrap.
     * @param lineFeedAtEos true to ensure that the stream ends with CRLF.
     */
    public WindowsLineEndingInputStream(final InputStream in, final boolean lineFeedAtEos) {
        super(in, lineFeedAtEos);
    }

    /**
     * Emits the trailing line ending at end of stream.
     * <p>
     * This is the end-of-stream half of the state machine. It relies on the inherited
     * {@code atSlashCr} / {@code atSlashLf} flags to know whether the stream already ended
     * with a {@code CR} or {@code LF}, and advances them as it emits characters so that
     * repeated calls converge on {@link org.apache.commons.io.IOUtils#EOF EOF}.
     * </p>
     *
     * @return The next char to output to the stream, or {@link org.apache.commons.io.IOUtils#EOF EOF}.
     */
    private int handleEos() {
        if (!lineFeedAtEos) {
            return EOF;
        }
        // Stream did not end with CR (and did not already end with CRLF): emit CR.
        if (!atSlashLf && !atSlashCr) {
            atSlashCr = true;
            return CR;
        }
        // Stream ended with CR but not CRLF: emit the completing LF.
        if (!atSlashLf) {
            atSlashCr = false;
            atSlashLf = true;
            return LF;
        }
        // Stream already ended with CRLF: nothing to add.
        return EOF;
    }

    /**
     * {@inheritDoc}
     * <p>
     * This method is {@code synchronized} to match the synchronization contract of the
     * wrapped stream and to keep the line-ending state machine internally consistent under
     * concurrent reads.
     * </p>
     */
    @Override
    public synchronized int read() throws IOException {
        if (atEos) {
            return handleEos();
        }
        // A previous bare LF was rewritten to CRLF: deliver the deferred LF first.
        if (pendingLf) {
            pendingLf = false;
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

        // A bare LF (not preceded by CR) becomes CRLF; defer the LF to the next call.
        if (target == LF && !previousWasCr) {
            pendingLf = true;
            return CR;
        }
        return target;
    }
}