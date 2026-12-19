/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches.components;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.youtube.patches.utils.ProtoNode;

/**
 * The continuation the live chat starts with, and its chat filter.
 * No Android code, so it can be tested on its own: loading
 * {@link CommentsFilter} in a unit test runs its static initializers,
 * which look up Android resources that do not exist there.
 */
final class LiveChatContinuation {

    /**
     * Field of the continuation with the parameters of the live chat.
     */
    private static final int LIVE_CHAT_PARAMETERS_FIELD = 119693434;
    /**
     * Field of the live chat parameters with the chat filter.
     */
    private static final int CHAT_FILTER_FIELD = 16;
    /**
     * Field of the chat filter with the filter mode.
     */
    private static final int CHAT_FILTER_MODE_FIELD = 1;
    /**
     * Field of the live chat parameters that repeats the chat filter mode.
     * Both fields carry the same mode in the continuations the server issues,
     * so both must be changed together or the continuation is inconsistent
     * and the chat does not load.
     */
    private static final int CHAT_TYPE_FIELD = 13;

    private static final long CHAT_FILTER_MODE_ALL_MESSAGES = 1;
    private static final long CHAT_FILTER_MODE_TOP_MESSAGES = 4;

    private LiveChatContinuation() {
    }

    /**
     * If the continuation must be re-encoded with the URL safe base64 alphabet.
     * <p>
     * The alphabet of the original continuation is kept: the server issues
     * standard base64 (URL encoded), and re-encoding it as URL safe changes
     * '+' and '/' into '-' and '_', which the app does not accept back.
     * A continuation without any alphabet specific character gives no clue,
     * and the rewritten bytes can introduce one. If it is URL encoded, the
     * result is URL encoded again, so a '+' or '/' of the standard alphabet
     * is percent encoded and never goes out raw. If it is not URL encoded,
     * the URL safe alphabet is used instead, so no raw '+' or '/' is added
     * to a continuation that had none.
     *
     * @param base64     The continuation, URL decoded if it was URL encoded.
     * @param urlEncoded If the continuation was URL encoded, and the result
     *                   will be URL encoded again.
     */
    static boolean useUrlSafeAlphabet(String base64, boolean urlEncoded) {
        if (base64.indexOf('-') >= 0 || base64.indexOf('_') >= 0) {
            return true;
        }
        if (base64.indexOf('+') >= 0 || base64.indexOf('/') >= 0) {
            return false;
        }
        return !urlEncoded;
    }

    /**
     * @return The continuation bytes with the chat filter set to all messages,
     *         or null if the continuation is not of top messages.
     */
    @Nullable
    static byte[] rewriteLiveChatFilter(byte[] continuation) throws Exception {
        List<ProtoNode> message = ProtoNode.parse(continuation);
        if (message == null) {
            return null;
        }

        // Every occurrence is collected, not only the first: a repeated field
        // can occur more than once, and leaving a top messages value behind
        // in any of them keeps the continuation inconsistent.
        List<ProtoNode> chatTypes = new ArrayList<>();
        List<ProtoNode> filterModes = new ArrayList<>();
        for (ProtoNode field : message) {
            if (field.getFieldNumber() != LIVE_CHAT_PARAMETERS_FIELD || field.children == null) {
                continue;
            }
            for (ProtoNode parameter : field.children) {
                if (parameter.getFieldNumber() == CHAT_TYPE_FIELD) {
                    chatTypes.add(parameter);
                } else if (parameter.getFieldNumber() == CHAT_FILTER_FIELD
                        && parameter.children != null) {
                    for (ProtoNode filterField : parameter.children) {
                        if (filterField.getFieldNumber() == CHAT_FILTER_MODE_FIELD) {
                            filterModes.add(filterField);
                        }
                    }
                }
            }
        }

        // Of a repeated singular field the last value is the one that counts.
        Long filterMode = lastVarint(filterModes);
        Long chatType = lastVarint(chatTypes);
        boolean topMessages = Long.valueOf(CHAT_FILTER_MODE_TOP_MESSAGES).equals(filterMode);
        // The repeated field can also be the only one still on top messages,
        // with the filter already on all messages or missing. That is the
        // same inconsistency, so it is corrected as well. Any other filter
        // mode is left alone, whatever the repeated field says.
        boolean inconsistentChatType = Long.valueOf(CHAT_FILTER_MODE_TOP_MESSAGES).equals(chatType)
                && (filterMode == null
                || Long.valueOf(CHAT_FILTER_MODE_ALL_MESSAGES).equals(filterMode));
        if (!topMessages && !inconsistentChatType) {
            return null;
        }

        // The patch sets the result on the app's proto. Both modes are one byte varints,
        // so the continuation keeps its length and any cached serialized size stays valid.
        setTopMessagesToAllMessages(chatTypes);
        setTopMessagesToAllMessages(filterModes);

        return ProtoNode.write(message);
    }

    @Nullable
    private static Long lastVarint(List<ProtoNode> fields) {
        Long value = null;
        for (ProtoNode field : fields) {
            Long varint = field.getVarint();
            if (varint != null) {
                value = varint;
            }
        }
        return value;
    }

    private static void setTopMessagesToAllMessages(List<ProtoNode> fields) {
        for (ProtoNode field : fields) {
            if (Long.valueOf(CHAT_FILTER_MODE_TOP_MESSAGES).equals(field.getVarint())) {
                field.setVarint(CHAT_FILTER_MODE_ALL_MESSAGES);
            }
        }
    }
}
