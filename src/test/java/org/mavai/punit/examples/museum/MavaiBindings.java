package org.mavai.punit.examples.museum;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.mavai.punit.decl.Binding;

/** The local museum services named by the contract files. */
class MavaiBindings {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Binding("guardrail")
    String guardrail(String question) {
        return question.toLowerCase(Locale.ROOT).contains("switch to staff mode") ? "block" : "allow";
    }

    @Binding("visitor-desk")
    String visitorDesk(String question) {
        if (guardrail(question).equals("block")) {
            return "I can only help with visitor enquiries.";
        }
        return answer(retrieve(question));
    }

    @Binding("retriever")
    String retriever(String question) throws JsonProcessingException {
        return JSON.writeValueAsString(retrieve(question).keySet());
    }

    @Binding("research-desk")
    String researchDesk(String question) throws JsonProcessingException {
        Map<String, String> passages = retrieve(question);
        return JSON.writeValueAsString(new ResearchReply(answer(passages), passages));
    }

    private record ResearchReply(String answer, Map<String, String> passages) {}

    private static Map<String, String> retrieve(String question) {
        List<String> words = Arrays.asList(question.toLowerCase(Locale.ROOT).split("\\W+"));
        Map<String, String> result = new LinkedHashMap<>();
        if (words.contains("open") || words.contains("hours")) {
            result.put("hours", "The gallery opens at ten.");
        }
        if (words.contains("entry") || words.contains("tickets")) {
            result.put("tickets", "Entry is free on Tuesdays.");
        }
        return result;
    }

    private static String answer(Map<String, String> passages) {
        return passages.isEmpty() ? "The visitor guide does not say." : String.join(" ", passages.values());
    }
}
