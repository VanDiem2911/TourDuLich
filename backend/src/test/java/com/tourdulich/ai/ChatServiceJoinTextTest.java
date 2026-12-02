package com.tourdulich.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Gemini có thể chia câu trả lời thành nhiều phần; phải ghép đủ, không chỉ lấy phần đầu (lỗi câu trả lời bị cụt). */
class ChatServiceJoinTextTest {

    private static Generation part(String text) {
        return new Generation(new AssistantMessage(text));
    }

    @Test
    void joinsAllPartsInOrderEvenWhenSplitMidWordOrMidLink() {
        ChatResponse r = new ChatResponse(List.of(part("Chào bạn! D"), part("ưới đây là [Tour: Singapore "), part("5N4Đ](/tours/32)")));
        assertEquals("Chào bạn! Dưới đây là [Tour: Singapore 5N4Đ](/tours/32)", ChatService.joinText(r));
    }

    @Test
    void singlePartIsReturnedUnchanged() {
        assertEquals("Xin chào", ChatService.joinText(new ChatResponse(List.of(part("Xin chào")))));
    }

    @Test
    void missingResponseGivesNullAndNoPartsGiveEmpty() {
        assertNull(ChatService.joinText(null));
        assertEquals("", ChatService.joinText(new ChatResponse(List.of())));
    }
}
