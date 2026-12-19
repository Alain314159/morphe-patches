/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches.components;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import app.morphe.extension.youtube.patches.utils.ProtoNode;

public class LiveChatContinuationTest {

    private static final int LIVE_CHAT_PARAMETERS_FIELD = 119693434;

    private static byte[] varint(int field, long value) throws Exception {
        return ProtoNode.encode(output -> output.writeUInt64(field, value));
    }

    private static byte[] chatFilter(long... modes) throws Exception {
        byte[][] fields = new byte[modes.length][];
        for (int i = 0; i < modes.length; i++) {
            fields[i] = varint(1, modes[i]);
        }
        return ProtoNode.encodeMessage(16, ProtoNode.concat(fields));
    }

    private static byte[] continuation(byte[]... parameters) throws Exception {
        return ProtoNode.encodeMessage(LIVE_CHAT_PARAMETERS_FIELD, ProtoNode.concat(parameters));
    }

    private static byte[] continuation(long chatType, long filterMode, boolean withChatType)
            throws Exception {
        return continuation(
                withChatType ? varint(13, chatType) : new byte[0],
                chatFilter(filterMode)
        );
    }

    @Test
    public void topMessagesBecomeAllMessagesInBothFields() throws Exception {
        assertArrayEquals(
                continuation(1, 1, true),
                LiveChatContinuation.rewriteLiveChatFilter(continuation(4, 4, true))
        );
    }

    @Test
    public void topMessagesWithoutChatTypeFieldBecomeAllMessages() throws Exception {
        assertArrayEquals(
                continuation(0, 1, false),
                LiveChatContinuation.rewriteLiveChatFilter(continuation(0, 4, false))
        );
    }

    @Test
    public void chatTypeLeftOnTopMessagesIsCorrected() throws Exception {
        // Field 13 still says top messages although the filter is already
        // on all messages: the inconsistent continuation is corrected.
        assertArrayEquals(
                continuation(1, 1, true),
                LiveChatContinuation.rewriteLiveChatFilter(continuation(4, 1, true))
        );
    }

    @Test
    public void repeatedFieldsAreAllCorrected() throws Exception {
        // Duplicated parameters, chat types, filters and filter modes:
        // no top messages value is left behind in any of them.
        byte[] topMessages = ProtoNode.concat(
                continuation(varint(13, 4), chatFilter(4, 4), varint(13, 4)),
                continuation(chatFilter(4), varint(13, 4))
        );
        byte[] allMessages = ProtoNode.concat(
                continuation(varint(13, 1), chatFilter(1, 1), varint(13, 1)),
                continuation(chatFilter(1), varint(13, 1))
        );
        assertArrayEquals(
                allMessages,
                LiveChatContinuation.rewriteLiveChatFilter(topMessages)
        );
    }

    @Test
    public void allMessagesAreLeftAlone() throws Exception {
        assertNull(LiveChatContinuation.rewriteLiveChatFilter(continuation(1, 1, true)));
    }

    @Test
    public void otherFilterModeIsLeftAlone() throws Exception {
        assertNull(LiveChatContinuation.rewriteLiveChatFilter(continuation(4, 2, true)));
    }

    @Test
    public void otherBytesAreLeftAlone() throws Exception {
        assertNull(LiveChatContinuation.rewriteLiveChatFilter(new byte[]{1, 2, 3}));
    }

    @Test
    public void urlSafeAlphabetIsKept() {
        assertTrue(LiveChatContinuation.useUrlSafeAlphabet("ab-_", false));
        assertTrue(LiveChatContinuation.useUrlSafeAlphabet("ab-_", true));
    }

    @Test
    public void standardAlphabetIsKept() {
        assertFalse(LiveChatContinuation.useUrlSafeAlphabet("ab+/", false));
        assertFalse(LiveChatContinuation.useUrlSafeAlphabet("ab+/", true));
    }

    @Test
    public void alphabetWithoutSpecificCharactersDoesNotAddRawStandardCharacters() {
        // No clue which alphabet it is, and the rewritten bytes can gain a
        // '+' or '/'. Without URL encoding they would go out raw, so the
        // URL safe alphabet is used. With URL encoding they are percent
        // encoded, and the standard alphabet is kept so no '-' or '_'
        // is introduced either.
        assertTrue(LiveChatContinuation.useUrlSafeAlphabet("abcd", false));
        assertFalse(LiveChatContinuation.useUrlSafeAlphabet("abcd", true));
    }
}
