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
package org.apache.commons.lang3.time;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Objects;
import java.util.TimeZone;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.Validate;

/**
 * Duration formatting utilities and constants. The following table describes the tokens
 * used in the pattern language for formatting.
 *
 * <table>
 *  <caption>Pattern Tokens</caption>
 *  <tr><th>character</th><th>duration element</th></tr>
 *  <tr><td>y</td><td>years</td></tr>
 *  <tr><td>M</td><td>months</td></tr>
 *  <tr><td>d</td><td>days</td></tr>
 *  <tr><td>H</td><td>hours</td></tr>
 *  <tr><td>m</td><td>minutes</td></tr>
 *  <tr><td>s</td><td>seconds</td></tr>
 *  <tr><td>S</td><td>milliseconds</td></tr>
 *  <tr><td>'text'</td><td>arbitrary text content</td></tr>
 *  <tr><td>''</td><td>literal single quote (apostrophe)</td></tr>
 * </table>
 *
 * A literal single quote is represented by a pair of consecutive single quotes ({@code ''}).
 * <p>
 * Token values are printed using decimal digits.
 * A token character can be repeated to ensure that the field occupies a certain minimum
 * size. Values will be left-padded with 0 unless padding is disabled in the method invocation.
 * </p>
 * <p>
 * Tokens can be marked as optional by surrounding them with brackets [ ]. These tokens will
 * only be printed if the token value is non-zero. Literals within optional blocks will only be
 * printed if the preceding non-literal token is non-zero. Leading optional literals will only
 * be printed if the following non-literal is non-zero.
 * Multiple optional blocks can be used to group literals with the desired token.
 * </p>
 * <p>
 * Notes on Optional Tokens:
 * </p>
 * <p>
 * <strong>Multiple optional tokens without literals can result in impossible to understand output.</strong>
 * </p>
 * <p>
 * <strong>Patterns where all tokens are optional can produce empty strings.</strong>
 * </p>
 * <p>
 * See the following examples.
 * </p>
 *
 * <table>
 * <caption>Example Output</caption>
 * <tr><th>pattern</th><th>Duration.ofDays(1)</th><th>Duration.ofHours(1)</th><th>Duration.ofMinutes(1)</th><th>Duration.ZERO</th></tr>
 * <tr><td>d'd'H'h'm'm's's'</td><td>1d0h0m0s</td><td>0d1h0m0s</td><td>0d0h1m0s</td><td>0d0h0m0s</td></tr>
 * <tr><td>d'd'[H'h'm'm']s's'</td><td>1d0s</td><td>0d1h0s</td><td>0d1m0s</td><td>0d0s</td></tr>
 * <tr><td>[d'd'H'h'm'm']s's'</td><td>1d0s</td><td>1h0s</td><td>1m0s</td><td>0s</td></tr>
 * <tr><td>[d'd'H'h'm'm's's']</td><td>1d</td><td>1h</td><td>1m</td><td></td></tr>
 * <tr><td>['{'d'}']HH':'mm</td><td>{1}00:00</td><td>01:00</td><td>00:01</td><td>00:00</td></tr>
 * <tr><td>['{'dd'}']['&lt;'HH'&gt;']['('mm')']</td><td>{01}</td><td>&lt;01&gt;</td><td>(00)</td><td></td></tr>
 * <tr><td>[dHms]</td><td>1</td><td>1</td><td>1</td><td></td></tr>
 * </table>
 * <p>
 * <strong>Note: Optional blocks cannot be nested.</strong>
 * </p>
 *
 * @since 2.1
 */
public class DurationFormatUtils {

    /**
     * Pattern used with {@link FastDateFormat} and {@link SimpleDateFormat} for the ISO 8601 period format used in durations.
     *
     * @see org.apache.commons.lang3.time.FastDateFormat
     * @see java.text.SimpleDateFormat
     */
    public static final String ISO_EXTENDED_FORMAT_PATTERN = "'P'yyyy'Y'M'M'd'DT'H'H'm'M's.SSS'S'";

    private static final int MONTHS_PER_YEAR = 12;

    private static final int HOURS_PER_DAY = 24;

    private static final int MINUTES_PER_HOUR = 60;

    private static final int SECONDS_PER_MINUTE = 60;

    /** The pattern behind {@link #formatDurationWords(long, boolean, boolean)}; the zero/singular clean-up there relies on this exact wording. */
    private static final String WORDS_PATTERN = "d' days 'H' hours 'm' minutes 's' seconds'";

    /** Unit names, singular, in the order the plural clean-up visits them. */
    private static final String[] WORDS_UNITS = {"second", "minute", "hour", "day"};

    /**
     * Element that is parsed from the format pattern.
     */
    static final class Token {

        /** Optional index of a token that is not inside an optional block. */
        private static final int NOT_OPTIONAL = -1;

        /** Empty array. */
        private static final Token[] EMPTY_ARRAY = {};

        /**
         * Determines whether a set of tokens contains a duration unit.
         *
         * @param tokens set to search.
         * @param value duration unit to find.
         * @return boolean {@code true} if contained.
         */
        static boolean containsTokenWithValue(final Token[] tokens, final Unit value) {
            return Stream.of(tokens).anyMatch(token -> token.getValue() == value);
        }

        /** The duration unit, or {@code null} for a literal token. */
        private final Unit value;

        /** The literal text, or {@code null} for a unit token. Mutable because the parser keeps appending to an open literal. */
        private final StringBuilder literal;

        private final int optionalIndex;

        private int count = 1;

        /**
         * Wraps a token around literal text.
         *
         * @param literal literal text to wrap, non-null.
         * @param optional whether the token is optional.
         * @param optionalIndex The index of the optional token within the pattern.
         */
        Token(final StringBuilder literal, final boolean optional, final int optionalIndex) {
            this(null, Objects.requireNonNull(literal, "literal"), optional, optionalIndex);
        }

        /**
         * Wraps a token around a duration unit.
         *
         * @param value duration unit to wrap, non-null.
         * @param optional whether the token is optional.
         * @param optionalIndex The index of the optional token within the pattern.
         */
        Token(final Unit value, final boolean optional, final int optionalIndex) {
            this(Objects.requireNonNull(value, "value"), null, optional, optionalIndex);
        }

        private Token(final Unit value, final StringBuilder literal, final boolean optional, final int optionalIndex) {
            this.value = value;
            this.literal = literal;
            this.optionalIndex = optional ? optionalIndex : NOT_OPTIONAL;
        }

        /**
         * Supports equality of this Token to another Token.
         *
         * @param obj2 Object to consider equality of.
         * @return boolean {@code true} if equal.
         */
        @Override
        public boolean equals(final Object obj2) {
            if (obj2 instanceof Token) {
                final Token tok2 = (Token) obj2;
                return value == tok2.value && count == tok2.count && Objects.equals(literalText(), tok2.literalText());
            }
            return false;
        }

        /**
         * Gets the current number of values represented.
         *
         * @return int number of values represented.
         */
        int getCount() {
            return count;
        }

        /**
         * Gets the literal text this token represents.
         *
         * @return the literal text, or null for a unit token.
         */
        CharSequence getLiteral() {
            return literal;
        }

        /**
         * Gets the index of the optional block this token belongs to.
         *
         * @return the block index, or a negative number if the token is not optional.
         */
        int getOptionalIndex() {
            return optionalIndex;
        }

        /**
         * Gets the duration unit this token represents.
         *
         * @return the duration unit, or null for a literal token.
         */
        Unit getValue() {
            return value;
        }

        /**
         * Computes a hash code from the duration unit or literal text, excluding the repetition count.
         *
         * @return The hash code for the token.
         */
        @Override
        public int hashCode() {
            return value != null ? value.hashCode() : literalText().hashCode();
        }

        /**
         * Adds another one of the value.
         */
        void increment() {
            count++;
        }

        /**
         * Tests whether this token is literal text rather than a duration unit.
         *
         * @return {@code true} for a literal token.
         */
        boolean isLiteral() {
            return literal != null;
        }

        private String literalText() {
            return literal == null ? null : literal.toString();
        }

        /**
         * Represents this token as a String.
         *
         * @return String representation of the token.
         */
        @Override
        public String toString() {
            return StringUtils.repeat(value != null ? value.toString() : literalText(), count);
        }
    }

    /**
     * Duration units recognized in format patterns.
     */
    enum Unit {
        YEAR('y'), MONTH('M'), DAY('d'), HOUR('H'), MINUTE('m'), SECOND('s'), MILLISECOND('S');

        private static final Unit[] VALUES = values();

        /**
         * Finds the unit written as a given pattern character.
         *
         * @param symbol the pattern character.
         * @return the unit, or {@code null} if the character is not a unit symbol.
         */
        static Unit fromSymbol(final char symbol) {
            for (final Unit unit : VALUES) {
                if (unit.symbol == symbol) {
                    return unit;
                }
            }
            return null;
        }

        private final char symbol;

        Unit(final char symbol) {
            this.symbol = symbol;
        }

        @Override
        public String toString() {
            return String.valueOf(symbol);
        }
    }

    /**
     * Mutable values of a duration or period, broken down from years to milliseconds.
     * <p>
     * Instances are created by one of the factories, adjusted by the stages used by
     * {@link DurationFormatUtils#formatPeriod(long, long, String, boolean, TimeZone)}, and then read by a {@link Renderer}.
     * </p>
     */
    private static final class DurationFields {

        /**
         * Splits a duration over the days-and-lower units that the tokens ask for; anything not asked for is folded into the next lower unit.
         *
         * @param durationMillis the non-negative duration.
         * @param tokens         the parsed pattern.
         * @return the fields; years and months are always 0.
         */
        static DurationFields ofDuration(final long durationMillis, final Token[] tokens) {
            final DurationFields fields = new DurationFields();
            long remaining = durationMillis;
            fields.days = wholeUnits(tokens, Unit.DAY, DateUtils.MILLIS_PER_DAY, remaining);
            remaining -= fields.days * DateUtils.MILLIS_PER_DAY;
            fields.hours = wholeUnits(tokens, Unit.HOUR, DateUtils.MILLIS_PER_HOUR, remaining);
            remaining -= fields.hours * DateUtils.MILLIS_PER_HOUR;
            fields.minutes = wholeUnits(tokens, Unit.MINUTE, DateUtils.MILLIS_PER_MINUTE, remaining);
            remaining -= fields.minutes * DateUtils.MILLIS_PER_MINUTE;
            fields.seconds = wholeUnits(tokens, Unit.SECOND, DateUtils.MILLIS_PER_SECOND, remaining);
            remaining -= fields.seconds * DateUtils.MILLIS_PER_SECOND;
            fields.milliseconds = remaining;
            return fields;
        }

        /**
         * Computes the field-by-field difference between two calendars. The result may contain negative fields, see the {@code borrow...} methods.
         *
         * @param start         the start of the period.
         * @param end           the end of the period.
         * @param calendarUnits whether years or months are requested; if not, days are counted directly.
         * @return the initial estimates.
         */
        static DurationFields between(final Calendar start, final Calendar end, final boolean calendarUnits) {
            final DurationFields fields = new DurationFields();
            fields.milliseconds = end.get(Calendar.MILLISECOND) - start.get(Calendar.MILLISECOND);
            fields.seconds = end.get(Calendar.SECOND) - start.get(Calendar.SECOND);
            fields.minutes = end.get(Calendar.MINUTE) - start.get(Calendar.MINUTE);
            fields.hours = end.get(Calendar.HOUR_OF_DAY) - start.get(Calendar.HOUR_OF_DAY);
            if (calendarUnits) {
                fields.days = end.get(Calendar.DAY_OF_MONTH) - start.get(Calendar.DAY_OF_MONTH);
                fields.months = end.get(Calendar.MONTH) - start.get(Calendar.MONTH);
                fields.years = end.get(Calendar.YEAR) - start.get(Calendar.YEAR);
            } else {
                // Without years or months, count local dates directly instead of visiting every intervening month.
                fields.days = localEpochDay(end) - localEpochDay(start);
            }
            return fields;
        }

        private static long wholeUnits(final Token[] tokens, final Unit unit, final long unitMillis, final long remainingMillis) {
            return Token.containsTokenWithValue(tokens, unit) ? remainingMillis / unitMillis : 0;
        }

        long years;
        long months;
        long days;
        long hours;
        long minutes;
        long seconds;
        long milliseconds;

        /**
         * Gets the value of one unit.
         *
         * @param unit the unit.
         * @return its value.
         */
        long get(final Unit unit) {
            switch (unit) {
            case YEAR:
                return years;
            case MONTH:
                return months;
            case DAY:
                return days;
            case HOUR:
                return hours;
            case MINUTE:
                return minutes;
            case SECOND:
                return seconds;
            case MILLISECOND:
                return milliseconds;
            default:
                throw new IllegalStateException("Unexpected duration unit: " + unit);
            }
        }

        /**
         * Turns negative milliseconds, seconds, minutes and hours into non-negative ones by borrowing from the next higher unit.
         */
        void borrowNegativeTimeFields() {
            while (milliseconds < 0) {
                milliseconds += DateUtils.MILLIS_PER_SECOND;
                seconds -= 1;
            }
            while (seconds < 0) {
                seconds += SECONDS_PER_MINUTE;
                minutes -= 1;
            }
            while (minutes < 0) {
                minutes += MINUTES_PER_HOUR;
                hours -= 1;
            }
            while (hours < 0) {
                hours += HOURS_PER_DAY;
                days -= 1;
            }
        }

        /**
         * Resolves negative days and months using the real month lengths, and folds years and months into lower units when the tokens do not ask for them.
         * <p>
         * Borrows the length of the month in which the period starts, so this walks {@code start} forward month by month.
         * </p>
         *
         * @param start  the start of the period; advanced as months are consumed.
         * @param tokens the parsed pattern.
         */
        void borrowNegativeCalendarFields(final Calendar start, final Token[] tokens) {
            while (days < 0) {
                days += start.getActualMaximum(Calendar.DAY_OF_MONTH);
                months -= 1;
                start.add(Calendar.MONTH, 1);
            }
            while (months < 0) {
                months += MONTHS_PER_YEAR;
                years -= 1;
            }
            if (!Token.containsTokenWithValue(tokens, Unit.YEAR) && years != 0) {
                months += MONTHS_PER_YEAR * years;
                years = 0;
            }
            if (!Token.containsTokenWithValue(tokens, Unit.MONTH)) {
                while (months > 0) {
                    days += start.getActualMaximum(Calendar.DAY_OF_MONTH);
                    months -= 1;
                    start.add(Calendar.MONTH, 1);
                }
            }
        }

        /**
         * Adds values of units that are not requested into the next lower unit. This allows the user to ask for the number of months and get the real count and
         * not just 0-11.
         *
         * @param tokens the parsed pattern.
         */
        void rollUpUnrequestedUnits(final Token[] tokens) {
            if (!Token.containsTokenWithValue(tokens, Unit.DAY)) {
                hours += HOURS_PER_DAY * days;
                days = 0;
            }
            if (!Token.containsTokenWithValue(tokens, Unit.HOUR)) {
                minutes += MINUTES_PER_HOUR * hours;
                hours = 0;
            }
            if (!Token.containsTokenWithValue(tokens, Unit.MINUTE)) {
                seconds += SECONDS_PER_MINUTE * minutes;
                minutes = 0;
            }
            if (!Token.containsTokenWithValue(tokens, Unit.SECOND)) {
                milliseconds += DateUtils.MILLIS_PER_SECOND * seconds;
                seconds = 0;
            }
        }
    }

    /**
     * Single-use parser that turns a format pattern into {@link Token}s.
     * <p>
     * The tokens are only used internally, so the literal buffers shared between this parser and its tokens cannot be reached by other threads.
     * </p>
     */
    private static final class PatternParser {

        private final String format;
        private final List<Token> tokens;
        /** The literal text still being extended, or {@code null}. Square brackets deliberately do not end it. */
        private StringBuilder literal;
        /** The unit token that a directly following repeat of the same character extends, or {@code null}. */
        private Token previousUnit;
        private boolean inQuotes;
        private boolean inOptional;
        private int optionalIndex = Token.NOT_OPTIONAL;
        private int position;

        PatternParser(final String format) {
            this.format = format;
            this.tokens = new ArrayList<>(format.length());
        }

        Token[] parse() {
            for (position = 0; position < format.length(); position++) {
                parseChar(format.charAt(position));
            }
            if (inQuotes) { // The quoted literal is not closed.
                throw new IllegalArgumentException("Unmatched quote in format: " + format);
            }
            if (inOptional) { // The optional block is not closed.
                throw new IllegalArgumentException("Unmatched optional in format: " + format);
            }
            return tokens.toArray(Token.EMPTY_ARRAY);
        }

        private void parseChar(final char ch) {
            if (inQuotes && ch != '\'') {
                literal.append(ch);
                return;
            }
            switch (ch) {
            case '[':
                openOptionalBlock();
                break;
            case ']':
                closeOptionalBlock();
                break;
            case '\'':
                parseQuote();
                break;
            default:
                final Unit unit = Unit.fromSymbol(ch);
                if (unit != null) {
                    addUnit(unit);
                } else {
                    appendLiteralChar(ch);
                }
            }
        }

        private void openOptionalBlock() {
            if (inOptional) {
                throw new IllegalArgumentException("Nested optional block at index: " + position);
            }
            optionalIndex++;
            inOptional = true;
            previousUnit = null;
        }

        private void closeOptionalBlock() {
            if (!inOptional) {
                throw new IllegalArgumentException("Attempting to close unopened optional block at index: " + position);
            }
            inOptional = false;
            previousUnit = null;
        }

        private void parseQuote() {
            final boolean escaped = position + 1 < format.length() && format.charAt(position + 1) == '\'';
            if (inQuotes) {
                if (escaped) {
                    // escaped quote '' -> append literal apostrophe, stay in literal
                    literal.append('\'');
                    position++;
                } else {
                    // end of literal
                    literal = null;
                    inQuotes = false;
                }
            } else if (escaped) {
                // standalone '' outside a literal -> emit a single apostrophe
                addLiteralToken(new StringBuilder("'"));
                literal = null;
                position++;
            } else {
                literal = addLiteralToken(new StringBuilder());
                inQuotes = true;
            }
            previousUnit = null;
        }

        private void appendLiteralChar(final char ch) {
            if (literal == null) {
                literal = addLiteralToken(new StringBuilder());
            }
            literal.append(ch);
            previousUnit = null;
        }

        private void addUnit(final Unit unit) {
            if (previousUnit != null && previousUnit.getValue() == unit) {
                previousUnit.increment();
            } else {
                previousUnit = new Token(unit, inOptional, optionalIndex);
                tokens.add(previousUnit);
            }
            literal = null;
        }

        private StringBuilder addLiteralToken(final StringBuilder text) {
            tokens.add(new Token(text, inOptional, optionalIndex));
            return text;
        }
    }

    /**
     * Renders tokens using the values in {@link DurationFields}, applying the rules for optional blocks.
     */
    private static final class Renderer {

        private final DurationFields fields;
        private final boolean padWithZeros;
        private final StringBuilder buffer = new StringBuilder();
        private boolean lastOutputSeconds;
        private boolean lastOutputZero;
        private int optionalStart = -1;
        private boolean firstOptionalNonLiteral;
        private int optionalIndex = Token.NOT_OPTIONAL;

        Renderer(final DurationFields fields, final boolean padWithZeros) {
            this.fields = fields;
            this.padWithZeros = padWithZeros;
        }

        String render(final Token[] tokens) {
            for (final Token token : tokens) {
                render(token);
            }
            return buffer.toString();
        }

        private boolean inOptional() {
            return optionalIndex > Token.NOT_OPTIONAL;
        }

        private void updateOptionalBlock(final Token token) {
            if (optionalIndex == token.getOptionalIndex()) {
                return;
            }
            optionalIndex = token.getOptionalIndex();
            if (inOptional()) {
                // entering new optional block
                optionalStart = buffer.length();
                lastOutputZero = false;
                firstOptionalNonLiteral = false;
            }
        }

        private void render(final Token token) {
            updateOptionalBlock(token);
            if (token.isLiteral()) {
                if (!inOptional() || !lastOutputZero) {
                    buffer.append(token.getLiteral());
                }
                return;
            }
            renderValue(token);
            // as soon as we hit first nonliteral in optional, check for literal prefix
            if (inOptional() && !firstOptionalNonLiteral) {
                firstOptionalNonLiteral = true;
                if (lastOutputZero) {
                    buffer.delete(optionalStart, buffer.length());
                }
            }
        }

        private void renderValue(final Token token) {
            final Unit unit = token.getValue();
            final long value = fields.get(unit);
            lastOutputZero = value == 0;
            if (!inOptional() || !lastOutputZero) {
                buffer.append(valueText(unit, value, token.getCount()));
            }
            lastOutputSeconds = unit == Unit.SECOND;
        }

        private String valueText(final Unit unit, final long value, final int count) {
            if (unit == Unit.MILLISECOND && lastOutputSeconds) {
                // ensure at least 3 digits are displayed even if padding is not selected
                return paddedValue(value, true, padWithZeros ? Math.max(3, count) : 3);
            }
            return paddedValue(value, padWithZeros, count);
        }
    }

    /**
     * The internal method to do the formatting.
     *
     * @param tokens  The tokens.
     * @param years  The number of years.
     * @param months  The number of months.
     * @param days  The number of days.
     * @param hours  The number of hours.
     * @param minutes  The number of minutes.
     * @param seconds  The number of seconds.
     * @param milliseconds  The number of milliseconds.
     * @param padWithZeros  whether to pad.
     * @return The formatted string.
     */
    static String format(final Token[] tokens, final long years, final long months, final long days, final long hours, final long minutes,
            final long seconds,
            final long milliseconds, final boolean padWithZeros) {
        final DurationFields fields = new DurationFields();
        fields.years = years;
        fields.months = months;
        fields.days = days;
        fields.hours = hours;
        fields.minutes = minutes;
        fields.seconds = seconds;
        fields.milliseconds = milliseconds;
        return format(tokens, fields, padWithZeros);
    }

    private static String format(final Token[] tokens, final DurationFields fields, final boolean padWithZeros) {
        return new Renderer(fields, padWithZeros).render(tokens);
    }

    /**
     * Formats the time gap as a string, using the specified format, and padding with zeros.
     * <p>
     * This method formats durations using the days and lower fields of the format pattern. Months and larger are not used.
     * </p>
     *
     * @param durationMillis The duration to format.
     * @param format         The way in which to format the duration, not null.
     * @return The formatted duration, not null.
     * @throws IllegalArgumentException Thrown if durationMillis is negative.
     */
    public static String formatDuration(final long durationMillis, final String format) {
        return formatDuration(durationMillis, format, true);
    }

    /**
     * Formats the time gap as a string, using the specified format. Padding the left-hand side of numbers with zeroes is optional.
     * <p>
     * This method formats durations using the days and lower fields of the format pattern. Months and larger are not used.
     * </p>
     *
     * @param durationMillis The duration to format.
     * @param format         The way in which to format the duration, not null.
     * @param padWithZeros   whether to pad the left-hand side of numbers with 0's.
     * @return The formatted duration, not null.
     * @throws IllegalArgumentException Thrown if durationMillis is negative.
     */
    public static String formatDuration(final long durationMillis, final String format, final boolean padWithZeros) {
        Validate.inclusiveBetween(0, Long.MAX_VALUE, durationMillis, "durationMillis must not be negative");
        final Token[] tokens = lexx(format);
        return format(tokens, DurationFields.ofDuration(durationMillis, tokens), padWithZeros);
    }

    /**
     * Formats the time gap as a string.
     * <p>
     * The format used is ISO 8601-like: {@code HH:mm:ss.SSS}.
     * </p>
     *
     * @param durationMillis The duration to format.
     * @return The formatted duration, not null.
     * @throws IllegalArgumentException Thrown if durationMillis is negative.
     */
    public static String formatDurationHMS(final long durationMillis) {
        return formatDuration(durationMillis, "HH:mm:ss.SSS");
    }

    /**
     * Formats the time gap as a string.
     * <p>
     * The format used is the ISO 8601 period format.
     * </p>
     * <p>
     * This method formats durations using the days and lower fields of the ISO format pattern, such as P7D6TH5M4.321S.
     * </p>
     *
     * @param durationMillis The duration to format.
     * @return The formatted duration, not null.
     * @throws IllegalArgumentException Thrown if durationMillis is negative.
     */
    public static String formatDurationISO(final long durationMillis) {
        return formatDuration(durationMillis, ISO_EXTENDED_FORMAT_PATTERN, false);
    }

    /**
     * Formats an elapsed time into a pluralization correct string.
     * <p>
     * This method formats durations using the days and lower fields of the format pattern. Months and larger are not used.
     * </p>
     *
     * @param durationMillis               The elapsed time to report in milliseconds.
     * @param suppressLeadingZeroElements  suppresses leading 0 elements.
     * @param suppressTrailingZeroElements suppresses trailing 0 elements.
     * @return The formatted text in days/hours/minutes/seconds, not null.
     * @throws IllegalArgumentException Thrown if durationMillis is negative.
     */
    public static String formatDurationWords(final long durationMillis, final boolean suppressLeadingZeroElements, final boolean suppressTrailingZeroElements) {
        // This method is generally replaceable by the format method, but
        // there are a series of tweaks and special cases that require
        // trickery to replicate.
        String duration = formatDuration(durationMillis, WORDS_PATTERN);
        if (suppressLeadingZeroElements) {
            // the added space is a temporary marker on the front. Like ^ in regexp.
            duration = removeSuccessively(" " + duration, " 0 days", " 0 hours", " 0 minutes");
            if (!duration.isEmpty()) {
                // strip the space off again
                duration = duration.substring(1);
            }
        }
        if (suppressTrailingZeroElements) {
            duration = removeSuccessively(duration, " 0 seconds", " 0 minutes", " 0 hours", " 0 days");
        }
        // handle plurals
        duration = " " + duration;
        for (final String unit : WORDS_UNITS) {
            duration = Strings.CS.replaceOnce(duration, " 1 " + unit + "s", " 1 " + unit);
        }
        return duration.trim();
    }

    /**
     * Formats the time gap as a string, using the specified format. Padding the left-hand side of numbers with zeroes is optional.
     *
     * @param startMillis The start of the duration.
     * @param endMillis   The end of the duration.
     * @param format      The way in which to format the duration, not null.
     * @return The formatted duration, not null.
     * @throws IllegalArgumentException Thrown if startMillis is greater than endMillis.
     */
    public static String formatPeriod(final long startMillis, final long endMillis, final String format) {
        return formatPeriod(startMillis, endMillis, format, true, TimeZone.getDefault());
    }

    /**
     * <p>
     * Formats the time gap as a string, using the specified format. Padding the left-hand side of numbers with zeroes is optional and the time zone may be
     * specified.
     * <p>
     * When calculating the difference between months/days, it chooses to calculate months first, borrowing the length of the month in which the period starts
     * when the number of days would otherwise be negative. So when working out the number of months and days between January 15th and March 10th, it chooses
     * 1 month and 26 days gained by choosing March -&gt; February = 1 month and then calculating days backwards, and not the 1 month and 23 days gained by
     * choosing January-&gt;February = 1 month and then calculating days forwards, as computed by {@link java.time.Period#between}.
     * </p>
     * <p>
     * For more control, the <a href="https://www.joda.org/joda-time/">Joda-Time</a> library is recommended.
     * </p>
     *
     * @param startMillis  The start of the duration.
     * @param endMillis    The end of the duration.
     * @param format       The way in which to format the duration, not null.
     * @param padWithZeros whether to pad the left-hand side of numbers with 0's.
     * @param timezone     The millis are defined in.
     * @return The formatted duration, not null.
     * @throws IllegalArgumentException Thrown if startMillis is greater than endMillis.
     */
    public static String formatPeriod(final long startMillis, final long endMillis, final String format, final boolean padWithZeros,
            final TimeZone timezone) {
        Validate.isTrue(startMillis <= endMillis, "startMillis must not be greater than endMillis");
        // Used to optimize for differences under 28 days and
        // called formatDuration(millis, format); however this did not work
        // over leap years.
        // TODO: Compare performance to see if anything was lost by
        // losing this optimization.
        final Token[] tokens = lexx(format);
        // fields are compared in the caller's time zone, so that e.g. the hours are not off around midnight
        final Calendar start = Calendar.getInstance(timezone);
        start.setTimeInMillis(startMillis);
        final Calendar end = Calendar.getInstance(timezone);
        end.setTimeInMillis(endMillis);
        final boolean calendarUnits = Token.containsTokenWithValue(tokens, Unit.YEAR) || Token.containsTokenWithValue(tokens, Unit.MONTH);
        final DurationFields fields = DurationFields.between(start, end, calendarUnits);
        // each initial estimate is adjusted in case it is under 0
        fields.borrowNegativeTimeFields();
        if (calendarUnits) {
            fields.borrowNegativeCalendarFields(start, tokens);
        }
        fields.rollUpUnrequestedUnits(tokens);
        return format(tokens, fields, padWithZeros);
    }

    /**
     * Formats the time gap as a string.
     * <p>
     * The format used is the ISO 8601 period format.
     * </p>
     *
     * @param startMillis The start of the duration to format.
     * @param endMillis   The end of the duration to format.
     * @return The formatted duration, not null.
     * @throws IllegalArgumentException Thrown if startMillis is greater than endMillis.
     */
    public static String formatPeriodISO(final long startMillis, final long endMillis) {
        return formatPeriod(startMillis, endMillis, ISO_EXTENDED_FORMAT_PATTERN, false, TimeZone.getDefault());
    }

    /**
     * Parses a classic date format string into Tokens
     *
     * @param format  The format to parse, not null.
     * @return array of Token[].
     */
    static Token[] lexx(final String format) {
        return new PatternParser(format).parse();
    }

    /**
     * Computes the local epoch day without overflowing at either end of the millisecond range.
     *
     * @param calendar the calendar to convert.
     * @return the local epoch day.
     */
    private static long localEpochDay(final Calendar calendar) {
        final long millis = calendar.getTimeInMillis();
        final long offset = (long) calendar.get(Calendar.ZONE_OFFSET) + calendar.get(Calendar.DST_OFFSET);
        return Math.floorDiv(millis, DateUtils.MILLIS_PER_DAY)
                + Math.floorDiv(Math.floorMod(millis, DateUtils.MILLIS_PER_DAY) + offset, DateUtils.MILLIS_PER_DAY);
    }

    /**
     * Converts a {@code long} to a {@link String} with optional zero padding.
     *
     * @param value        The value to convert.
     * @param padWithZeros whether to pad with zeroes.
     * @param count        The size to pad to (ignored if {@code padWithZeros} is false).
     * @return The string result.
     */
    private static String paddedValue(final long value, final boolean padWithZeros, final int count) {
        final String longString = Long.toString(value);
        return padWithZeros ? StringUtils.leftPad(longString, count, '0') : longString;
    }

    /**
     * Removes each element once, in the order given, and stops at the first element that is not found.
     *
     * @param text     the text to remove from.
     * @param elements the elements to remove, in order.
     * @return the text without the removed elements.
     */
    private static String removeSuccessively(final String text, final String... elements) {
        String result = text;
        for (final String element : elements) {
            final String removed = Strings.CS.replaceOnce(result, element, StringUtils.EMPTY);
            if (removed.length() == result.length()) {
                break;
            }
            result = removed;
        }
        return result;
    }

    /**
     * DurationFormatUtils instances should NOT be constructed in standard programming.
     * <p>
     * This constructor is public to permit tools that require a JavaBean instance to operate.
     * </p>
     *
     * @deprecated TODO Make private in 4.0.
     */
    @Deprecated
    public DurationFormatUtils() {
        // empty
    }

}
