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

import java.util.List;

/**
 * Allows a {@link StrBuilder} to operate as a {@link StrTokenizer}.
 * <p>
 * Extracted from {@link StrBuilder} as a standalone, package-private view class so that
 * {@link StrBuilder} itself is not also acting as a reader, tokenizer and writer implementation.
 * The behavior is unchanged from the original inner-class implementation; it still relies on
 * package-private access to {@link StrBuilder}'s protected {@code buffer} field.
 * </p>
 */
final class StrBuilderTokenizer extends StrTokenizer {

    /** The builder being tokenized. */
    private final StrBuilder sb;

    /**
     * Creates a new tokenizer over the given builder.
     *
     * @param sb the builder to tokenize.
     */
    StrBuilderTokenizer(final StrBuilder sb) {
        this.sb = sb;
    }

    /** {@inheritDoc} */
    @Override
    public String getContent() {
        final String str = super.getContent();
        if (str == null) {
            return sb.toString();
        }
        return str;
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> tokenize(final char[] chars, final int offset, final int count) {
        if (chars == null) {
            return super.tokenize(sb.buffer, 0, sb.size());
        }
        return super.tokenize(chars, offset, count);
    }
}
