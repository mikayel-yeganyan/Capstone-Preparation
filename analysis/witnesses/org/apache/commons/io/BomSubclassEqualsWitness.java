package org.apache.commons.io;

/**
 * Witness for panel pair P05 (M01 ByteOrderMark, deepseek).
 * ByteOrderMark is public and non-final with a public constructor, so subclasses are legal.
 * Prints whether a subclass instance with identical bytes is equal to the base constant, in both directions.
 */
public class BomSubclassEqualsWitness {

    static final class TaggedBom extends ByteOrderMark {
        private static final long serialVersionUID = 1L;

        TaggedBom() {
            super("UTF-8", 0xEF, 0xBB, 0xBF);
        }
    }

    public static void main(final String[] args) {
        final TaggedBom sub = new TaggedBom();
        System.out.println("BASE_EQUALS_SUB=" + ByteOrderMark.UTF_8.equals(sub)
                + " SUB_EQUALS_BASE=" + sub.equals(ByteOrderMark.UTF_8)
                + " BASE_EQUALS_COPY=" + ByteOrderMark.UTF_8.equals(new ByteOrderMark("UTF-8", 0xEF, 0xBB, 0xBF)));
    }
}
