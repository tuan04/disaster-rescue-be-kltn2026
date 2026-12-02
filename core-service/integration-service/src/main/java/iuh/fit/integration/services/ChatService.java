package iuh.fit.integration.services;

import lombok.extern.slf4j.Slf4j;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatService {

    private final ChatClient chatClient;

    public String chat(String userPrompt) {
        String result = chatClient.prompt()
                .user(userPrompt)
                .call()
                .content();
        log.info("event=chat_response_returned service=integration-service resultPresent={}", result != null);
        return result;
    }
}
