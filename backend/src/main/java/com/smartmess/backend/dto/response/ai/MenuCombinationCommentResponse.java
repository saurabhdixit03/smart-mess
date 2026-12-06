package com.smartmess.backend.dto.response.ai;

/**
 * One customer comment that supports a menu combination.
 *
 * <p>An overall meal comment describes the complete meal. A
 * pair-member comment describes one of the two primary Sabji dishes
 * of the combination. The two are reported separately, so the
 * attribution of each comment is never lost.
 *
 * <p>The comment text is sanitized before it is reported.
 *
 * @param text        the sanitized comment text
 * @param occurrences how many times the comment was reported
 */
public record MenuCombinationCommentResponse(

        String text,

        long occurrences
) {
}
