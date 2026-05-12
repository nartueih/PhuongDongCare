package tn.pi.controllers;

import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.pi.Repostory.AppointmentRepository;
import tn.pi.Repostory.DoctorRepository;
import tn.pi.entities.Appointment;
import tn.pi.entities.Doctor;
import tn.pi.entities.DoctorEmploymentStatus;
import tn.pi.entities.User;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/appointments")
public class AppointmentController {

    private static final LocalTime WORK_START = LocalTime.of(8, 0);
    private static final LocalTime WORK_END = LocalTime.of(17, 0);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final String STATUS_CANCELLED = "Cancelled";

    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;

    public AppointmentController(AppointmentRepository appointmentRepository,
                                 DoctorRepository doctorRepository) {
        this.appointmentRepository = appointmentRepository;
        this.doctorRepository = doctorRepository;
    }

    @GetMapping
    public String listDoctors(Model model, HttpSession session) {
        User user = getLoggedInUser(session);
        if (user == null) {
            return "redirect:/login";
        }

        List<Doctor> doctors = doctorRepository.findAll()
                .stream()
                .filter(this::isActiveDoctor)
                .collect(Collectors.toList());

        model.addAttribute("doctors", doctors);
        return "appointments";
    }

    @GetMapping("/book/{doctorId}")
    public String showAppointmentForm(@PathVariable Long doctorId,
                                      Model model,
                                      HttpSession session,
                                      RedirectAttributes redirectAttributes) {
        User user = getLoggedInUser(session);
        if (user == null) {
            return "redirect:/login";
        }

        Optional<Doctor> doctorOpt = doctorRepository.findById(doctorId);
        if (doctorOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy bác sĩ.");
            return "redirect:/appointments";
        }

        Doctor doctor = doctorOpt.get();
        if (!isActiveDoctor(doctor)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bác sĩ hiện chưa ở trạng thái hoạt động.");
            return "redirect:/appointments";
        }

        model.addAttribute("doctor", doctor);
        model.addAttribute("user", user);

        if (!model.containsAttribute("selectedDate")) {
            model.addAttribute("selectedDate", LocalDate.now());
        }
        if (!model.containsAttribute("selectedTime")) {
            model.addAttribute("selectedTime", formatTime(WORK_START));
        }

        return "appointment_form";
    }

    @PostMapping("/book")
    public String bookAppointment(@RequestParam Long doctorId,
                                  @RequestParam Long userId,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                  @RequestParam @DateTimeFormat(pattern = "HH:mm") LocalTime time,
                                  HttpSession session,
                                  RedirectAttributes redirectAttributes) {
        User loggedInUser = getLoggedInUser(session);
        if (loggedInUser == null) {
            return "redirect:/login";
        }

        if (!loggedInUser.getId().equals(userId)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Phiên đăng nhập không hợp lệ. Vui lòng thử lại.");
            return "redirect:/appointments/book/" + doctorId;
        }

        Optional<Doctor> doctorOpt = doctorRepository.findById(doctorId);
        if (doctorOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy bác sĩ.");
            return "redirect:/appointments";
        }

        Doctor doctor = doctorOpt.get();
        if (!isActiveDoctor(doctor)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bác sĩ hiện chưa ở trạng thái hoạt động.");
            return "redirect:/appointments";
        }

        if (date.isBefore(LocalDate.now())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không thể đặt lịch cho ngày trong quá khứ.");
            redirectAttributes.addFlashAttribute("selectedDate", date);
            redirectAttributes.addFlashAttribute("selectedTime", formatTime(time));
            return "redirect:/appointments/book/" + doctorId;
        }

        Optional<LocalTime> normalizedSlotOpt = normalizeRequestedSlot(time);
        if (normalizedSlotOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Khung giờ làm việc là từ 08:00 đến 17:00, mỗi lịch hẹn 1 giờ.");
            redirectAttributes.addFlashAttribute("selectedDate", date);
            return "redirect:/appointments/book/" + doctorId;
        }

        LocalTime normalizedSlot = normalizedSlotOpt.get();
        if (isSlotOccupied(doctor, date, normalizedSlot, null)) {
            Optional<LocalTime> suggested = findNextAvailableSlot(doctor, date, normalizedSlot.plusHours(1), null);

            redirectAttributes.addFlashAttribute("errorMessage",
                    "Khung giờ " + formatTime(normalizedSlot) + " đã có lịch hẹn. Vui lòng chọn giờ khác.");
            suggested.ifPresent(value -> redirectAttributes.addFlashAttribute("suggestedTime", formatTime(value)));
            redirectAttributes.addFlashAttribute("selectedDate", date);
            redirectAttributes.addFlashAttribute("selectedTime", formatTime(normalizedSlot));
            return "redirect:/appointments/book/" + doctorId;
        }

        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setUser(loggedInUser);
        appointment.setDate(date);
        appointment.setTime(normalizedSlot);
        appointment.setStatus("Scheduled");
        appointment.setPrice(50.0);
        appointmentRepository.save(appointment);

        return "redirect:/dashboard";
    }

    @GetMapping("/update/{id}")
    public String showUpdateForm(@PathVariable Long id,
                                 Model model,
                                 HttpSession session) {
        User loggedInUser = getLoggedInUser(session);
        if (loggedInUser == null) {
            return "redirect:/login";
        }

        Optional<Appointment> appointmentOpt = appointmentRepository.findById(id);
        if (appointmentOpt.isEmpty()) {
            return "redirect:/dashboard";
        }

        Appointment appointment = appointmentOpt.get();
        if (!appointment.getUser().getId().equals(loggedInUser.getId())) {
            return "redirect:/dashboard";
        }

        model.addAttribute("appointment", appointment);
        if (!model.containsAttribute("selectedDate")) {
            model.addAttribute("selectedDate", appointment.getDate());
        }
        if (!model.containsAttribute("selectedTime")) {
            model.addAttribute("selectedTime", formatTime(appointment.getTime()));
        }
        if (!model.containsAttribute("selectedStatus")) {
            model.addAttribute("selectedStatus", appointment.getStatus());
        }
        return "update-appointment";
    }

    @PostMapping("/update/{id}")
    public String updateAppointment(@PathVariable Long id,
                                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                    @RequestParam @DateTimeFormat(pattern = "HH:mm") LocalTime time,
                                    @RequestParam String status,
                                    HttpSession session,
                                    RedirectAttributes redirectAttributes) {
        User loggedInUser = getLoggedInUser(session);
        if (loggedInUser == null) {
            return "redirect:/login";
        }

        Optional<Appointment> appointmentOpt = appointmentRepository.findById(id);
        if (appointmentOpt.isEmpty()) {
            return "redirect:/dashboard";
        }

        Appointment appointment = appointmentOpt.get();
        if (!appointment.getUser().getId().equals(loggedInUser.getId())) {
            return "redirect:/dashboard";
        }

        if (date.isBefore(LocalDate.now())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không thể cập nhật lịch vào ngày trong quá khứ.");
            redirectAttributes.addFlashAttribute("selectedDate", date);
            redirectAttributes.addFlashAttribute("selectedTime", formatTime(time));
            redirectAttributes.addFlashAttribute("selectedStatus", status);
            return "redirect:/appointments/update/" + id;
        }

        Optional<LocalTime> normalizedSlotOpt = normalizeRequestedSlot(time);
        if (normalizedSlotOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Khung giờ làm việc là từ 08:00 đến 17:00, mỗi lịch hẹn 1 giờ.");
            redirectAttributes.addFlashAttribute("selectedDate", date);
            redirectAttributes.addFlashAttribute("selectedStatus", status);
            return "redirect:/appointments/update/" + id;
        }

        LocalTime normalizedSlot = normalizedSlotOpt.get();

        if (!isCancelledStatus(status) && isSlotOccupied(appointment.getDoctor(), date, normalizedSlot, id)) {
            Optional<LocalTime> suggested = findNextAvailableSlot(
                    appointment.getDoctor(), date, normalizedSlot.plusHours(1), id);

            redirectAttributes.addFlashAttribute("errorMessage",
                    "Khung giờ " + formatTime(normalizedSlot) + " đã có lịch hẹn. Vui lòng chọn giờ khác.");
            suggested.ifPresent(value -> redirectAttributes.addFlashAttribute("suggestedTime", formatTime(value)));
            redirectAttributes.addFlashAttribute("selectedDate", date);
            redirectAttributes.addFlashAttribute("selectedTime", formatTime(normalizedSlot));
            redirectAttributes.addFlashAttribute("selectedStatus", status);
            return "redirect:/appointments/update/" + id;
        }

        appointment.setDate(date);
        appointment.setTime(normalizedSlot);
        appointment.setStatus(status);
        appointmentRepository.save(appointment);

        return "redirect:/dashboard";
    }

    @PostMapping("/delete/{id}")
    public String deleteAppointment(@PathVariable Long id, HttpSession session) {
        User loggedInUser = getLoggedInUser(session);
        if (loggedInUser == null) {
            return "redirect:/login";
        }

        Optional<Appointment> appointmentOpt = appointmentRepository.findById(id);
        if (appointmentOpt.isPresent() && appointmentOpt.get().getUser().getId().equals(loggedInUser.getId())) {
            appointmentRepository.deleteById(id);
        }
        return "redirect:/dashboard";
    }

    @GetMapping("/notifications/unread")
    @ResponseBody
    public ResponseEntity<List<Map<String, Object>>> getUnreadNotifications(HttpSession session) {
        User loggedInUser = getLoggedInUser(session);
        if (loggedInUser == null) {
            return ResponseEntity.status(401).build();
        }

        List<Map<String, Object>> notifications = new ArrayList<>();
        List<Appointment> userAppointments = appointmentRepository.findByUser(loggedInUser);

        for (Appointment appointment : userAppointments) {
            if (Boolean.TRUE.equals(appointment.getCalled())
                    && !Boolean.TRUE.equals(appointment.getCallAcknowledged())
                    && hasText(appointment.getCallMessage())) {
                notifications.add(buildNotificationPayload(
                        appointment,
                        "CALL",
                        "Đến lượt vào khám",
                        appointment.getCallMessage(),
                        appointment.getCalledAt()));
            }

            if (appointment.getResultReadyAt() != null
                    && !Boolean.TRUE.equals(appointment.getResultAcknowledged())
                    && hasText(appointment.getResultMessage())) {
                notifications.add(buildNotificationPayload(
                        appointment,
                        "RESULT",
                        "Đã có kết quả sau khi kê đơn",
                        appointment.getResultMessage(),
                        appointment.getResultReadyAt()));
            }
        }

        notifications.sort((a, b) -> {
            LocalDateTime createdAtA = (LocalDateTime) a.get("_createdAt");
            LocalDateTime createdAtB = (LocalDateTime) b.get("_createdAt");
            if (createdAtA == null && createdAtB == null) {
                return 0;
            }
            if (createdAtA == null) {
                return 1;
            }
            if (createdAtB == null) {
                return -1;
            }
            return createdAtB.compareTo(createdAtA);
        });
        notifications.forEach(item -> item.remove("_createdAt"));

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(notifications);
    }

    @PostMapping("/notifications/{id}/ack")
    public String acknowledgeNotification(@PathVariable Long id,
                                          @RequestParam(defaultValue = "CALL") String type,
                                          HttpSession session) {
        User loggedInUser = getLoggedInUser(session);
        if (loggedInUser == null) {
            return "redirect:/login";
        }

        acknowledgeNotificationForUser(id, type, loggedInUser);
        return "redirect:/dashboard";
    }

    @PostMapping("/notifications/{id}/ack-json")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> acknowledgeNotificationJson(@PathVariable Long id,
                                                                           @RequestParam(defaultValue = "CALL") String type,
                                                                           HttpSession session) {
        User loggedInUser = getLoggedInUser(session);
        if (loggedInUser == null) {
            return ResponseEntity.status(401).build();
        }

        boolean updated = acknowledgeNotificationForUser(id, type, loggedInUser);
        Map<String, Object> response = new HashMap<>();
        response.put("success", updated);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @GetMapping("/next-available")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getNextAvailableSlot(
            @RequestParam Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(pattern = "HH:mm") LocalTime time,
            @RequestParam(required = false) Long excludeAppointmentId) {

        Map<String, Object> response = new HashMap<>();

        Optional<Doctor> doctorOpt = doctorRepository.findById(doctorId);
        if (doctorOpt.isEmpty()) {
            response.put("available", false);
            response.put("message", "Không tìm thấy bác sĩ.");
            return ResponseEntity.badRequest().body(response);
        }

        if (date.isBefore(LocalDate.now())) {
            response.put("available", false);
            response.put("message", "Ngày đã chọn nằm trong quá khứ.");
            return ResponseEntity.ok(response);
        }

        Optional<LocalTime> normalizedSlotOpt = normalizeRequestedSlot(time == null ? WORK_START : time);
        if (normalizedSlotOpt.isEmpty()) {
            response.put("available", false);
            response.put("message", "Khung giờ làm việc là từ 08:00 đến 17:00.");
            return ResponseEntity.ok(response);
        }

        LocalTime requestedSlot = normalizedSlotOpt.get();
        boolean occupied = isSlotOccupied(doctorOpt.get(), date, requestedSlot, excludeAppointmentId);

        if (!occupied) {
            response.put("available", true);
            response.put("requestedTime", formatTime(requestedSlot));
            response.put("suggestedTime", formatTime(requestedSlot));
            response.put("message", "Khung giờ này đang trống.");
            return ResponseEntity.ok(response);
        }

        Optional<LocalTime> suggested = findNextAvailableSlot(
                doctorOpt.get(), date, requestedSlot.plusHours(1), excludeAppointmentId);

        response.put("available", false);
        response.put("requestedTime", formatTime(requestedSlot));
        if (suggested.isPresent()) {
            response.put("suggestedTime", formatTime(suggested.get()));
            response.put("message", "Giờ đã chọn đã có lịch. Có thể đặt vào khung giờ " + formatTime(suggested.get()) + ".");
        } else {
            response.put("message", "Hôm nay bác sĩ đã kín lịch.");
        }

        return ResponseEntity.ok(response);
    }

    private User getLoggedInUser(HttpSession session) {
        return (User) session.getAttribute("loggedInUser");
    }

    private boolean isActiveDoctor(Doctor doctor) {
        return doctor.getEmploymentStatus() == DoctorEmploymentStatus.DANG_HOAT_DONG;
    }

    private Optional<LocalTime> normalizeRequestedSlot(LocalTime requestedTime) {
        if (requestedTime == null) {
            return Optional.of(WORK_START);
        }

        LocalTime normalized = requestedTime.withSecond(0).withNano(0);
        if (normalized.getMinute() != 0) {
            normalized = normalized.plusHours(1).withMinute(0);
        }

        if (normalized.isBefore(WORK_START)) {
            normalized = WORK_START;
        }
        if (normalized.isAfter(WORK_END)) {
            return Optional.empty();
        }
        return Optional.of(normalized.withMinute(0));
    }

    private boolean isSlotOccupied(Doctor doctor,
                                   LocalDate date,
                                   LocalTime candidateStart,
                                   Long excludedAppointmentId) {
        LocalTime candidateEnd = candidateStart.plusHours(1);
        List<Appointment> appointments = appointmentRepository.findByDoctorAndDateOrderByTimeAsc(doctor, date);

        for (Appointment appointment : appointments) {
            if (excludedAppointmentId != null && excludedAppointmentId.equals(appointment.getId())) {
                continue;
            }
            if (appointment.getTime() == null || isCancelledStatus(appointment.getStatus())) {
                continue;
            }

            LocalTime existingStart = appointment.getTime().withSecond(0).withNano(0);
            LocalTime existingEnd = existingStart.plusHours(1);
            boolean overlaps = candidateStart.isBefore(existingEnd) && existingStart.isBefore(candidateEnd);
            if (overlaps) {
                return true;
            }
        }
        return false;
    }

    private Optional<LocalTime> findNextAvailableSlot(Doctor doctor,
                                                      LocalDate date,
                                                      LocalTime fromTime,
                                                      Long excludedAppointmentId) {
        Optional<LocalTime> fromSlotOpt = normalizeRequestedSlot(fromTime);
        if (fromSlotOpt.isEmpty()) {
            return Optional.empty();
        }

        LocalTime slot = fromSlotOpt.get();
        while (!slot.isAfter(WORK_END)) {
            if (!isSlotOccupied(doctor, date, slot, excludedAppointmentId)) {
                return Optional.of(slot);
            }
            slot = slot.plusHours(1);
        }
        return Optional.empty();
    }

    private boolean acknowledgeNotificationForUser(Long appointmentId, String type, User loggedInUser) {
        Optional<Appointment> appointmentOpt = appointmentRepository.findById(appointmentId);
        if (appointmentOpt.isEmpty()) {
            return false;
        }

        Appointment appointment = appointmentOpt.get();
        if (appointment.getUser() == null || !appointment.getUser().getId().equals(loggedInUser.getId())) {
            return false;
        }

        if ("RESULT".equalsIgnoreCase(type)) {
            appointment.setResultAcknowledged(true);
        } else {
            appointment.setCallAcknowledged(true);
        }
        appointmentRepository.save(appointment);
        return true;
    }

    private Map<String, Object> buildNotificationPayload(Appointment appointment,
                                                         String type,
                                                         String title,
                                                         String message,
                                                         LocalDateTime createdAt) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("id", appointment.getId());
        payload.put("type", type);
        payload.put("title", title);
        payload.put("message", message);
        payload.put("doctor", appointment.getDoctor() != null ? appointment.getDoctor().getUsername() : "");
        payload.put("room", appointment.getDoctor() != null ? appointment.getDoctor().getRoom() : "");
        payload.put("createdAt", createdAt != null ? createdAt.toString() : "");
        payload.put("date", appointment.getDate() != null ? appointment.getDate().format(DATE_FORMATTER) : "");
        payload.put("time", appointment.getTime() != null ? formatTime(appointment.getTime()) : "");
        payload.put("_createdAt", createdAt);
        return payload;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean isCancelledStatus(String status) {
        return status != null && STATUS_CANCELLED.equalsIgnoreCase(status);
    }

    private String formatTime(LocalTime time) {
        return time.format(TIME_FORMATTER);
    }
}
