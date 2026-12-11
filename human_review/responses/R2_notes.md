# R2 think-aloud notes

## 1. P03 – ObservableInputStream (18 min)
- Read the whole diff, it is short. Took a while to understand what notify/notifyRead is for.
- read() used to have its own if/else: EOF -> finished, else -> noteDataByte. Now it calls notifyRead(null, 0, result, ioe).
- notifyRead has `else if (result > 0)`. For read() the result is the byte value, so 0 is a valid byte... that one would be skipped now?
- Unused IOSupplier import, not a behavior thing. Going REGRESSION but only conf 3, I'm not super sure about stream stuff.

## 2. P08 – EqualsBuilder (14 min)
- First part is all the same for-loop replaced with appendElements(lhs.length, i -> append(...)). Checked the helper: same `i < length && isEquals`. OK.
- resolveLeafClass: tried both cases (rhs subclass, lhs subclass) on paper, I get the same class as the old nested ifs.
- After that lots of javadoc and pattern-matching instanceof, skimmed. shouldTestField is the same condition moved.
- Nothing obvious, NO_REGRESSION.

## 3. P11 – FastDateParser (13 min)
- lookupAllowingTrailingPeriod replaces the "get, then get with '.'" code. Same.
- simpleQuote: counted the case labels vs the string "\\^$.|?*+()[{" – 12 both. ok.
- Switch expression with yield; the 'Z' case used to fall through to 'z', now it calls the same method directly. Looks the same.
- Don't really know date parsing, conf 3.

## 4. P02 – CharSequenceInputStream (11 min)
- Mostly removing `this.` and pulling repeated code into helpers.
- resetEncodingState does clear/flip before rewind, reset() did rewind first – different buffers so should not matter?
- readBufferedBytes / skipBufferedBytes do min, get/position, position += – same as before. NO_REGRESSION.

## 5. P10 – IOUtils (12 min)
- Big chunk turning ScratchBytes/ScratchChars into AbstractScratch<A>. Hard to follow with the ThreadLocal Holder, but get()/close() seem to do the same thing as the Object[] version.
- checkFromToIndex: 4 -> "null".length(), same.
- skip(): the comment says it avoids clear-on-close but the code is a try-with-resources so close runs. Confusing. Also the buffer is released before it is used? But skip ignores the data. Not confident enough to call it a bug -> NO_REGRESSION, conf 2.
- (break after this one, ~15 min. stopped for the day)

## 6. P06 – DurationFormatUtils (18 min)
- 1000+ lines. Read the start carefully: constants moved, Token constructors now chain to a private one, count = 1 by default. Fine.
- Unit symbol changed from String to char, toString uses String.valueOf. OK.
- Then whole new DurationFields / PatternParser / Renderer classes. Gave up reading in detail, skimmed.
- Looked at formatDurationWords: removeSuccessively + loop over WORDS_UNITS for plurals. Seems same.
- NO_REGRESSION, but conf 2, I really can't say for the middle part.

## 7. P01 – NumberUtils (6 min)
- max/min of three with if chains -> Math.max(Math.max(a,b),c). Same result. Casts are fine because the result is one of the inputs.
- Easy one, conf 4.

## 8. P12 – WindowsLineEndingInputStream (9 min)
- Renamed injectSlashLf -> pendingLineFeed. The `if (!atEos)` block moved after the EOF return, which is the same thing.
- Traced "a\nb" and "a\r\nb" quickly, same output. NO_REGRESSION.

## 9. P05 – ByteOrderMark (10 min)
- equals: instanceof -> getClass() != obj.getClass(). The comment literally says subclasses are not equal anymore.
- Opened V1 to check: `public class ByteOrderMark`, not final, so someone could subclass.
- matches(): removed the `bytes == test` shortcut, but the loop would return true for the same array anyway. Fine.
- Flagging equals, conf 3 (maybe it is "intended" but the task says behavior must be the same).

## 10. P09 – Fraction (14 min)
- createNormalized has the same MIN_VALUE checks as the old getFraction(int,int). getFraction(String) uses parseWithArithmeticWrap, same try/catch.
- Loop variables in getFraction(double) moved inside the loop. ok.
- Rest is mostly javadoc alignment and comments, skimmed. gcd helper does Math.abs on both; denominator was positive before anyway I think.
- NO_REGRESSION, conf 3.
- (break, ~1 day)

## 11. P07 – ThresholdingOutputStream (9 min)
- The three write() methods now call private write(byteCount, writer). Order: checkThreshold, write, written += – same as before.
- Objects.requireNonNullElse = the null ternary. TODO comments moved into SuppressWarnings. NO_REGRESSION.

## 12. P04 – StrBuilder (4 min)
- One hunk. appendNewLine now append(ternary); return this. append(String) returns this already. Same. Done.
