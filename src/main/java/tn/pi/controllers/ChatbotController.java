package tn.pi.controllers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import tn.pi.Repostory.AppointmentRepository;
import tn.pi.Repostory.DoctorRepository;
import tn.pi.entities.Appointment;
import tn.pi.entities.Doctor;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/chat")
public class ChatbotController {

    private static final Logger log = LoggerFactory.getLogger(ChatbotController.class);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final RestTemplate restTemplate;
    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;

    private final String rasaWebhookUrl;
    private final boolean ollamaEnabled;
    private final String ollamaUrl;
    private final String ollamaModel;

    public ChatbotController(
            AppointmentRepository appointmentRepository,
            DoctorRepository doctorRepository,
            @Value("${chatbot.rasa.url:http://localhost:5005/webhooks/rest/webhook}") String rasaWebhookUrl,
            @Value("${chatbot.ollama.enabled:false}") boolean ollamaEnabled,
            @Value("${chatbot.ollama.url:http://localhost:11434/api/generate}") String ollamaUrl,
            @Value("${chatbot.ollama.model:llama3.1:8b}") String ollamaModel,
            @Value("${chatbot.timeout.ms:5000}") int timeoutMs
    ) {
        this.appointmentRepository = appointmentRepository;
        this.doctorRepository = doctorRepository;
        this.rasaWebhookUrl = rasaWebhookUrl;
        this.ollamaEnabled = ollamaEnabled;
        this.ollamaUrl = ollamaUrl;
        this.ollamaModel = ollamaModel;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        this.restTemplate = new RestTemplate(factory);
    }

    @PostMapping
    public Map<String, Object> chat(@RequestBody Map<String, String> request) {
        String sender = request.getOrDefault("sender", "web-user");
        String message = request.getOrDefault("message", "").trim();

        Map<String, Object> responseBody = new HashMap<>();
        List<String> replies = new ArrayList<>();
        responseBody.put("replies", replies);

        if (message.isEmpty()) {
            replies.add("Vui lòng nhập nội dung câu hỏi.");
            return responseBody;
        }

        Optional<String> detectedSpecialization = detectSpecializationBySymptoms(message);
        if (detectedSpecialization.isPresent()) {
            replies.addAll(buildDoctorRecommendationReplies(detectedSpecialization.get()));
            return responseBody;
        }

        try {
            Map<String, String> rasaPayload = new HashMap<>();
            rasaPayload.put("sender", sender);
            rasaPayload.put("message", message);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, String>> entity = new HttpEntity<>(rasaPayload, headers);

            ResponseEntity<List> rasaResponse = restTemplate.exchange(
                    rasaWebhookUrl,
                    HttpMethod.POST,
                    entity,
                    List.class
            );

            if (rasaResponse.getBody() != null) {
                for (Object item : rasaResponse.getBody()) {
                    if (item instanceof Map<?, ?> mapItem) {
                        Object text = mapItem.get("text");
                        if (text != null && !text.toString().isBlank()) {
                            replies.add(text.toString());
                        }
                    }
                }
            }

            boolean shouldUseOllama = shouldUseOllamaFallback(replies)
                    || (looksLikeSymptomMessage(message) && !containsDoctorRecommendation(replies));
            if (shouldUseOllama) {
                Optional<OllamaDecision> decision = askOllamaForDecision(message);
                if (decision.isPresent()) {
                    OllamaDecision d = decision.get();
                    Optional<String> specializationFromLlm = mapSpecializationFromText(d.specialization);
                    if (specializationFromLlm.isPresent()) {
                        replies.clear();
                        replies.addAll(buildDoctorRecommendationReplies(specializationFromLlm.get()));
                        if (!d.answer.isBlank()) {
                            replies.add(d.answer);
                        }
                    } else if (!d.answer.isBlank()) {
                        replies.clear();
                        replies.add(d.answer);
                    }
                }
            }

            if (replies.isEmpty()) {
                replies.add("Tôi chưa có câu trả lời phù hợp. Bạn có thể diễn đạt rõ hơn được không?");
            }
        } catch (RestClientResponseException ex) {
            log.error("Rasa response error. status={}, body={}", ex.getStatusCode(), ex.getResponseBodyAsString(), ex);
            replies.add("Chatbot tạm thời không kết nối được. Bạn hãy thử lại sau.");
        } catch (Exception ex) {
            log.error("Rasa connection error to {}: {}", rasaWebhookUrl, ex.getMessage(), ex);
            replies.add("Chatbot tạm thời không kết nối được. Bạn hãy thử lại sau.");
        }

        return responseBody;
    }

    private Optional<OllamaDecision> askOllamaForDecision(String userMessage) {
        if (!ollamaEnabled) {
            return Optional.empty();
        }
        try {
            String prompt = """
                    Ban la tro ly y te.
                    Nhiem vu:
                    1) Neu tin nhan co trieu chung, xac dinh 1 chuyen khoa phu hop nhat.
                    2) Neu khong xac dinh duoc thi tra ve NONE.
                    3) Cau tra loi ngan gon, de hieu.

                    Dinh dang bat buoc:
                    SPECIALIZATION: <ten chuyen khoa hoac NONE>
                    ANSWER: <cau tra loi ngan gon>+

                    Tin nhan benh nhan: %s
                    """.formatted(userMessage);

            Map<String, Object> payload = new HashMap<>();
            payload.put("model", ollamaModel);
            payload.put("prompt", prompt);
            payload.put("stream", false);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

            ResponseEntity<Map> response = restTemplate.exchange(ollamaUrl, HttpMethod.POST, entity, Map.class);
            if (response.getBody() == null) {
                return Optional.empty();
            }
            Object responseText = response.getBody().get("response");
            if (responseText == null) {
                return Optional.empty();
            }
            return parseOllamaDecision(responseText.toString());
        } catch (Exception ex) {
            log.warn("Ollama fallback unavailable: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private Optional<OllamaDecision> parseOllamaDecision(String raw) {
        String specialization = "";
        String answer = "";
        for (String line : raw.split("\\R")) {
            String normalizedLine = line.trim();
            if (normalizedLine.toUpperCase().startsWith("SPECIALIZATION:")) {
                specialization = normalizedLine.substring("SPECIALIZATION:".length()).trim();
            } else if (normalizedLine.toUpperCase().startsWith("ANSWER:")) {
                answer = normalizedLine.substring("ANSWER:".length()).trim();
            }
        }
        if (specialization.isBlank() && answer.isBlank()) {
            answer = raw.trim();
        }
        return Optional.of(new OllamaDecision(specialization, answer));
    }

    private boolean shouldUseOllamaFallback(List<String> replies) {
        if (replies.isEmpty()) {
            return true;
        }
        String joined = normalizeText(String.join(" ", replies));
        return joined.contains("chua hieu")
                || joined.contains("chua co cau tra loi")
                || joined.contains("dien dat ro hon")
                || joined.contains("khong ket noi duoc")
                || joined.contains("chua co trong kich ban");
    }

    private boolean looksLikeSymptomMessage(String message) {
        String normalized = normalizeText(message);
        return normalized.contains("dau")
                || normalized.contains("sot")
                || normalized.contains("met")
                || normalized.contains("te")
                || normalized.contains("ngua")
                || normalized.contains("ho")
                || normalized.contains("kho tho")
                || normalized.contains("trieu chung")
                || normalized.contains("bi");
    }

    private boolean containsDoctorRecommendation(List<String> replies) {
        String joined = normalizeText(String.join(" ", replies));
        return joined.contains("chuyen khoa")
                || joined.contains("goi y bac si")
                || joined.contains("lich cua bs");
    }

    private Optional<String> mapSpecializationFromText(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String normalized = normalizeText(text);
        if (normalized.equals("none")) {
            return Optional.empty();
        }
        if (normalized.contains("rang") || normalized.contains("nha khoa") || normalized.contains("ham mat")) {
            return Optional.of("Răng hàm mặt");
        }
        if (normalized.contains("mat") || normalized.contains("nhan khoa")) {
            return Optional.of("Mắt");
        }
        if (normalized.contains("tim")) {
            return Optional.of("Tim mạch");
        }
        if (normalized.contains("tieu hoa") || normalized.contains("da day")) {
            return Optional.of("Tiêu hóa");
        }
        if (normalized.contains("da lieu")) {
            return Optional.of("Da liễu");
        }
        if (normalized.contains("tai mui hong") || normalized.contains("ent")) {
            return Optional.of("Tai mũi họng");
        }
        if (normalized.contains("than kinh")) {
            return Optional.of("Thần kinh");
        }
        if (normalized.contains("co xuong khop") || normalized.contains("xuong khop")) {
            return Optional.of("Cơ xương khớp");
        }
        if (normalized.contains("noi tong quat") || normalized.contains("da khoa") || normalized.contains("general")) {
            return Optional.of("Nội tổng quát");
        }
        return Optional.empty();
    }

    private Optional<String> detectSpecializationBySymptoms(String rawMessage) {
        String message = normalizeText(rawMessage);
        Set<String> tokens = tokenize(message);

        Map<String, List<String>> specialtyKeywords = new HashMap<>();
        specialtyKeywords.put("Nội tổng quát", List.of(
                "sot", "met moi", "dau dau", "chong mat", "cam", "viem hong", "kho chiu trong nguoi"
        ));
        specialtyKeywords.put("Tim mạch", List.of(
                "dau nguc", "kho tho", "hoi hop", "tim dap nhanh", "cao huyet ap", "danh trong nguc"
        ));
        specialtyKeywords.put("Tiêu hóa", List.of(
                "dau bung", "tieu chay", "tao bon", "day hoi", "tron nguoc", "non", "buon non"
        ));
        specialtyKeywords.put("Da liễu", List.of(
                "noi man", "ngua", "phat ban", "mun", "di ung da", "cham", "viem da"
        ));
        specialtyKeywords.put("Tai mũi họng", List.of(
                "viem hong", "dau hong", "sung amidan", "nghet mui", "so mui", "u tai", "dau tai"
        ));
        specialtyKeywords.put("Thần kinh", List.of(
                "mat ngu", "te tay chan", "dau nua dau", "co giat", "run tay", "giam tri nho"
        ));
        specialtyKeywords.put("Cơ xương khớp", List.of(
                "dau lung", "dau khop", "moi vai", "teo co", "cung khop", "dau goi", "thoat vi"
        ));
        specialtyKeywords.put("Mắt", List.of(
                "dau mat", "mo mat", "nhin mo", "mat mo", "do mat", "cay mat", "nhuc mat", "kho mat", "chay nuoc mat", "nhin doi"
        ));
        specialtyKeywords.put("Răng hàm mặt", List.of(
                "dau rang", "sung loi", "chay mau chan rang", "sau rang", "viem loi", "nhoi rang", "te rang"
        ));

        for (Map.Entry<String, List<String>> entry : specialtyKeywords.entrySet()) {
            boolean matched = entry.getValue().stream().anyMatch(keyword -> matchesKeyword(message, tokens, keyword));
            if (matched) {
                return Optional.of(entry.getKey());
            }
        }

        return Optional.empty();
    }

    private List<String> buildDoctorRecommendationReplies(String specialization) {
        List<String> replies = new ArrayList<>();
        List<String> aliases = buildSpecializationAliases(specialization);
        List<Doctor> doctors = findDoctorsByAliases(aliases);
        doctors = doctors.stream()
                .filter(d -> doctorMatchesDetectedSpecialty(d, specialization))
                .collect(Collectors.toList());
        boolean fallbackToGeneral = false;

        if (doctors.isEmpty()) {
            List<String> generalAliases = List.of("Đa khoa", "Da khoa", "General", "Nội tổng quát", "Noi tong quat");
            doctors = findDoctorsByAliases(generalAliases);
            fallbackToGeneral = !doctors.isEmpty();
        }

        replies.add("Với biểu hiện bạn mô tả, bạn nên khám chuyên khoa: " + specialization + ".");

        if (doctors.isEmpty()) {
            replies.add("Hiện chưa tìm thấy bác sĩ phù hợp trong hệ thống. Bạn có thể thử tìm bác sĩ Nội tổng quát hoặc liên hệ hotline 1900 1806.");
            return replies;
        }

        if (fallbackToGeneral) {
            replies.add("Hiện chưa có bác sĩ đúng chuyên khoa này trong hệ thống, mình đề xuất bác sĩ Đa khoa để khám sàng lọc ban đầu.");
        }

        String doctorList = doctors.stream()
                .limit(3)
                .map(d -> "- BS. " + d.getUsername() + " (" + d.getSpecialization() + ")")
                .collect(Collectors.joining("\n"));

        replies.add("Gợi ý bác sĩ phù hợp:\n" + doctorList);
        replies.addAll(buildAvailabilityReplies(doctors));
        replies.add("Bạn có thể đăng nhập và đặt lịch để được tư vấn chi tiết hơn.");
        return replies;
    }

    private boolean doctorMatchesDetectedSpecialty(Doctor doctor, String detectedSpecialization) {
        String spec = normalizeText(doctor.getSpecialization());
        String detected = normalizeText(detectedSpecialization);
        Set<String> tokens = tokenize(spec);

        if (detected.contains("rang")) {
            return containsApproxToken(tokens, "rang")
                    || (containsApproxToken(tokens, "ham") && containsApproxToken(tokens, "mat"))
                    || spec.contains("nha khoa")
                    || spec.contains("dental")
                    || spec.contains("dentist");
        }
        if (detected.contains("mat")) {
            return containsApproxToken(tokens, "mat")
                    || spec.contains("nhan khoa")
                    || spec.contains("ophthalmology");
        }
        if (detected.contains("tim")) {
            return spec.contains("tim") || spec.contains("cardio");
        }
        if (detected.contains("tieu hoa")) {
            return spec.contains("tieu hoa") || spec.contains("gastro");
        }
        if (detected.contains("da lieu")) {
            return spec.contains("da lieu") || spec.contains("derm");
        }
        if (detected.contains("tai mui hong")) {
            return spec.contains("tai mui hong") || spec.contains("ent");
        }
        if (detected.contains("than kinh")) {
            return spec.contains("than kinh") || spec.contains("neuro");
        }
        if (detected.contains("co xuong khop")) {
            return spec.contains("co xuong khop") || spec.contains("ortho");
        }
        if (detected.contains("noi tong quat")) {
            return spec.contains("noi") || spec.contains("general") || spec.contains("da khoa");
        }
        return true;
    }

    private List<String> buildSpecializationAliases(String specialization) {
        String normalized = normalizeText(specialization);
        if (normalized.contains("mat")) {
            return List.of("Mắt", "Nhãn khoa", "Mat", "Nhan khoa", "Ophthalmology");
        }
        if (normalized.contains("rang")) {
            return List.of("Răng hàm mặt", "Rang ham mat", "Răng", "Rang", "Ham mat", "Dental", "Dentist", "Odonto");
        }
        if (normalized.contains("noi tong quat")) {
            return List.of("Nội", "Nội tổng quát", "Noi tong quat", "General", "Đa khoa", "Da khoa");
        }
        if (normalized.contains("tim")) {
            return List.of("Tim mạch", "Tim mach", "Cardio");
        }
        if (normalized.contains("tieu hoa")) {
            return List.of("Tiêu hóa", "Tieu hoa", "Gastro");
        }
        if (normalized.contains("da lieu")) {
            return List.of("Da liễu", "Da lieu", "Derm");
        }
        if (normalized.contains("tai mui hong")) {
            return List.of("Tai mũi họng", "Tai mui hong", "ENT");
        }
        if (normalized.contains("than kinh")) {
            return List.of("Thần kinh", "Than kinh", "Neuro");
        }
        if (normalized.contains("co xuong khop")) {
            return List.of("Cơ xương khớp", "Co xuong khop", "Ortho");
        }
        return List.of(specialization);
    }

    private boolean matchesKeyword(String message, Set<String> tokens, String keyword) {
        String normalizedKeyword = normalizeText(keyword);
        if (normalizedKeyword.contains(" ")) {
            if (message.contains(normalizedKeyword)) {
                return true;
            }
            String[] words = normalizedKeyword.split("\\s+");
            for (String word : words) {
                if (!containsApproxToken(tokens, word)) {
                    return false;
                }
            }
            return true;
        }
        return containsApproxToken(tokens, normalizedKeyword);
    }

    private List<Doctor> findDoctorsByAliases(List<String> aliases) {
        List<Doctor> doctors = aliases.stream()
                .flatMap(alias -> doctorRepository.findBySpecializationContainingIgnoreCase(alias).stream())
                .collect(Collectors.toMap(Doctor::getId, d -> d, (a, b) -> a))
                .values()
                .stream()
                .filter(d -> aliases.stream().anyMatch(alias -> specializationMatchesAlias(d.getSpecialization(), alias)))
                .sorted(Comparator.comparing(Doctor::getUsername))
                .collect(Collectors.toList());

        if (!doctors.isEmpty()) {
            return doctors;
        }

        return doctorRepository.findAll().stream()
                .filter(d -> aliases.stream().anyMatch(alias -> specializationMatchesAlias(d.getSpecialization(), alias)))
                .sorted(Comparator.comparing(Doctor::getUsername))
                .collect(Collectors.toList());
    }

    private boolean specializationMatchesAlias(String doctorSpecialization, String alias) {
        String spec = normalizeText(doctorSpecialization);
        String target = normalizeText(alias);
        Set<String> specTokens = tokenize(spec);

        if (target.contains(" ")) {
            String[] parts = target.split("\\s+");
            for (String part : parts) {
                if (!containsApproxToken(specTokens, part)) {
                    return false;
                }
            }
            return true;
        }
        return containsApproxToken(specTokens, target);
    }

    private List<String> buildAvailabilityReplies(List<Doctor> doctors) {
        List<String> replies = new ArrayList<>();
        LocalDate today = LocalDate.now();

        for (Doctor doctor : doctors.stream().limit(2).toList()) {
            List<Appointment> todayAppointments = appointmentRepository.findByDoctorAndDateOrderByTimeAsc(doctor, today);
            Set<LocalTime> bookedTimes = todayAppointments.stream()
                    .map(Appointment::getTime)
                    .collect(Collectors.toCollection(HashSet::new));

            String bookedText;
            if (todayAppointments.isEmpty()) {
                bookedText = "Hôm nay chưa có lịch hẹn nào.";
            } else {
                bookedText = "Hôm nay đã có lịch: " + todayAppointments.stream()
                        .map(a -> a.getTime().format(TIME_FORMAT))
                        .collect(Collectors.joining(", ")) + ".";
            }

            LocalTime nextAvailable = findNextAvailableSlot(bookedTimes);
            String nextText = nextAvailable != null
                    ? "Khung giờ trống kế tiếp gợi ý: " + nextAvailable.format(TIME_FORMAT) + "."
                    : "Hôm nay đã kín lịch từ 08:00 đến 16:00, bạn có thể đặt ngày khác.";

            replies.add("Lịch của BS. " + doctor.getUsername() + ": " + bookedText + " " + nextText);
        }

        return replies;
    }

    private LocalTime findNextAvailableSlot(Set<LocalTime> bookedTimes) {
        LocalTime start = LocalTime.of(8, 0);
        LocalTime endExclusive = LocalTime.of(17, 0);
        for (LocalTime slot = start; slot.isBefore(endExclusive); slot = slot.plusHours(1)) {
            if (!bookedTimes.contains(slot)) {
                return slot;
            }
        }
        return null;
    }

    private boolean containsApproxToken(Set<String> tokens, String target) {
        if (tokens.contains(target)) {
            return true;
        }

        if (target.length() < 4) {
            return false;
        }

        for (String token : tokens) {
            if (Math.abs(token.length() - target.length()) > 1) {
                continue;
            }
            if (editDistance(token, target) <= 1) {
                return true;
            }
        }
        return false;
    }

    private int editDistance(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            dp[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            dp[0][j] = j;
        }

        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(
                        Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                );
            }
        }
        return dp[a.length()][b.length()];
    }

    private Set<String> tokenize(String message) {
        if (message == null || message.isBlank()) {
            return Set.of();
        }
        String cleaned = message.replaceAll("[^\\p{L}\\p{N}\\s]", " ");
        String[] parts = cleaned.split("\\s+");
        Set<String> tokens = new HashSet<>();
        for (String p : parts) {
            if (!p.isBlank()) {
                tokens.add(p);
            }
        }
        return tokens;
    }

    private String normalizeText(String input) {
        if (input == null) {
            return "";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase()
                .trim();
        return normalized.replace('đ', 'd');
    }

    private static class OllamaDecision {
        private final String specialization;
        private final String answer;

        private OllamaDecision(String specialization, String answer) {
            this.specialization = specialization == null ? "" : specialization;
            this.answer = answer == null ? "" : answer;
        }
    }
}
