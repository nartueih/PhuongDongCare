package tn.pi.controllers;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.pi.Repostory.AppointmentRepository;
import tn.pi.Repostory.ReviewRepository;
import tn.pi.Services.DoctorService;
import tn.pi.entities.AppRole;
import tn.pi.entities.Appointment;
import tn.pi.entities.Doctor;
import tn.pi.entities.DoctorEmploymentStatus;
import tn.pi.entities.Review;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Controller
@RequestMapping("/doctor")
public class DoctorController {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final Path DOCTOR_UPLOAD_DIR = Paths.get("uploads", "doctors");
    private static final long MAX_IMAGE_SIZE_BYTES = 3L * 1024 * 1024;
    private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp"
    );
    private static final Set<String> ALLOWED_IMAGE_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");

    private final DoctorService doctorService;
    private final AppointmentRepository appointmentRepository;
    private final ReviewRepository reviewRepository;

    @Autowired
    public DoctorController(DoctorService doctorService,
                            AppointmentRepository appointmentRepository,
                            ReviewRepository reviewRepository) {
        this.doctorService = doctorService;
        this.appointmentRepository = appointmentRepository;
        this.reviewRepository = reviewRepository;
    }

    @GetMapping("/register")
    public String register(Model model, HttpSession session) {
        model.addAttribute("doctor", new Doctor());
        transferSessionMessage(session, model);
        return "doctor-register";
    }

    @PostMapping("/createDoctor")
    public String createDoctor(@Valid @ModelAttribute("doctor") Doctor doctor,
                               BindingResult result,
                               @RequestParam(value = "profileImage", required = false) MultipartFile profileImage,
                               HttpSession session) {
        if (result.hasErrors()) {
            return "doctor-register";
        }

        boolean emailExists = doctorService.checkEmail(doctor.getEmail());
        if (emailExists) {
            session.setAttribute("msg", "Email đã tồn tại.");
            return "redirect:/doctor/register";
        }

        doctor.setRole(AppRole.DOCTOR);
        doctor.setEmploymentStatus(DoctorEmploymentStatus.CHO_DUYET);
        doctor.setRoom(normalizeRoom(doctor.getRoom()));
        Doctor savedDoctor = doctorService.createDoctor(doctor);

        String uploadError = saveDoctorPhoto(savedDoctor, profileImage);
        if (uploadError == null && profileImage != null && !profileImage.isEmpty()) {
            doctorService.updateDoctor(savedDoctor);
            session.setAttribute("msg", "Đăng ký bác sĩ thành công. Ảnh đại diện đã được lưu, vui lòng chờ quản trị viên duyệt tài khoản.");
        } else if (uploadError != null) {
            session.setAttribute("msg", "Đăng ký bác sĩ thành công, nhưng chưa lưu được ảnh đại diện: " + uploadError);
        } else {
            session.setAttribute("msg", "Đăng ký bác sĩ thành công. Vui lòng chờ quản trị viên duyệt tài khoản.");
        }
        return "redirect:/login";
    }

    @GetMapping("/login")
    public String doctorLogin() {
        return "redirect:/login";
    }

    @PostMapping("/signin")
    public String doctorSignIn(@RequestParam String email,
                               @RequestParam String password,
                               HttpSession session) {
        Optional<Doctor> doctorOptional = doctorService.findByEmail(email);

        if (doctorOptional.isPresent()) {
            Doctor doctor = doctorOptional.get();

            if (doctor.getPassword().equals(password)) {
                DoctorEmploymentStatus status = doctor.getEmploymentStatus();
                if (status == null || status == DoctorEmploymentStatus.CHO_DUYET) {
                    session.setAttribute("msg", "Tài khoản của bạn đang chờ duyệt.");
                    return "redirect:/login";
                }

                if (status == DoctorEmploymentStatus.NGHI_VIEC) {
                    session.setAttribute("msg", "Tài khoản của bạn đã nghỉ việc và không còn hoạt động.");
                    return "redirect:/login";
                }

                session.setAttribute("loggedInDoctor", doctor);
                session.setAttribute("loggedInRole", AppRole.DOCTOR.name());
                return "redirect:/doctor/dashboard";
            }
        }

        session.setAttribute("msg", "Email hoặc mật khẩu không đúng.");
        return "redirect:/login";
    }

    @GetMapping("/dashboard")
    public String doctorDashboard(Model model, HttpSession session) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");

        if (loggedInDoctor == null) {
            return "redirect:/login";
        }
        if (!isActiveDoctor(loggedInDoctor, session)) {
            return "redirect:/login";
        }

        List<Appointment> appointments = appointmentRepository.findByDoctor(loggedInDoctor);
        LocalDate today = LocalDate.now();
        long todayAppointments = appointments.stream()
                .filter(appointment -> today.equals(appointment.getDate()))
                .count();
        long pendingAppointments = appointments.stream()
                .filter(appointment -> isStatus(appointment.getStatus(), "pending"))
                .count();
        long completedAppointments = appointments.stream()
                .filter(appointment -> isStatus(appointment.getStatus(), "completed"))
                .count();
        long waitingAcknowledgement = appointments.stream()
                .filter(appointment -> Boolean.TRUE.equals(appointment.getCalled()))
                .filter(appointment -> !Boolean.TRUE.equals(appointment.getCallAcknowledged()))
                .count();

        transferSessionMessage(session, model);
        model.addAttribute("appointments", appointments);
        model.addAttribute("doctor", loggedInDoctor);
        model.addAttribute("todayAppointments", todayAppointments);
        model.addAttribute("pendingAppointments", pendingAppointments);
        model.addAttribute("completedAppointments", completedAppointments);
        model.addAttribute("waitingAcknowledgement", waitingAcknowledgement);
        populateDoctorReviewSummary(model, loggedInDoctor);

        return "doctor-dashboard";
    }

    @GetMapping("/appointments/live")
    @ResponseBody
    public ResponseEntity<List<Map<String, Object>>> getDoctorAppointmentsLive(HttpSession session) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");
        if (loggedInDoctor == null || !isActiveDoctor(loggedInDoctor, session)) {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(List.of());
        }

        List<Map<String, Object>> liveData = appointmentRepository.findByDoctor(loggedInDoctor).stream()
                .map(appointment -> {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("id", appointment.getId());
                    payload.put("patientName", appointment.getUser() != null ? appointment.getUser().getFullName() : "");
                    payload.put("date", appointment.getDate() != null ? appointment.getDate().format(DATE_FORMATTER) : "");
                    payload.put("time", appointment.getTime() != null ? appointment.getTime().format(TIME_FORMATTER) : "");
                    payload.put("status", appointment.getStatus() != null ? appointment.getStatus() : "");
                    payload.put("called", Boolean.TRUE.equals(appointment.getCalled()));
                    payload.put("callAcknowledged", Boolean.TRUE.equals(appointment.getCallAcknowledged()));
                    payload.put("resultReady", appointment.getResultReadyAt() != null
                            && !Boolean.TRUE.equals(appointment.getResultAcknowledged()));
                    payload.put("resultMessage", appointment.getResultMessage() != null ? appointment.getResultMessage() : "");
                    payload.put("calledAt", appointment.getCalledAt() != null ? appointment.getCalledAt().toString() : "");
                    return payload;
                })
                .toList();

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(liveData);
    }

    @GetMapping("/profile")
    public String doctorProfile(Model model, HttpSession session) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");

        if (loggedInDoctor == null) {
            return "redirect:/login";
        }
        if (!isActiveDoctor(loggedInDoctor, session)) {
            return "redirect:/login";
        }

        transferSessionMessage(session, model);
        model.addAttribute("doctor", loggedInDoctor);
        populateDoctorReviewSummary(model, loggedInDoctor);
        return "doctor-profile";
    }

    @GetMapping("/reviews")
    public String doctorReviews(Model model, HttpSession session) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");

        if (loggedInDoctor == null) {
            return "redirect:/login";
        }
        if (!isActiveDoctor(loggedInDoctor, session)) {
            return "redirect:/login";
        }

        transferSessionMessage(session, model);
        List<Review> reviews = reviewRepository.findByDoctorIdOrderByCreatedAtDesc(loggedInDoctor.getId());

        model.addAttribute("doctor", loggedInDoctor);
        model.addAttribute("reviews", reviews);
        populateDoctorReviewSummary(model, loggedInDoctor);
        return "doctor-reviews";
    }

    @GetMapping("/profile/edit")
    public String editDoctorProfile(Model model, HttpSession session) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");

        if (loggedInDoctor == null) {
            return "redirect:/login";
        }
        if (!isActiveDoctor(loggedInDoctor, session)) {
            return "redirect:/login";
        }

        transferSessionMessage(session, model);
        model.addAttribute("doctor", loggedInDoctor);
        return "doctor-edit-profile";
    }

    @PostMapping("/profile/update")
    public String updateDoctorProfile(@Valid @ModelAttribute("doctor") Doctor updatedDoctor,
                                      BindingResult result,
                                      @RequestParam(value = "profileImage", required = false) MultipartFile profileImage,
                                      HttpSession session,
                                      Model model) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");

        if (loggedInDoctor == null) {
            return "redirect:/login";
        }
        if (!isActiveDoctor(loggedInDoctor, session)) {
            return "redirect:/login";
        }

        if (result.hasErrors()) {
            model.addAttribute("doctor", updatedDoctor);
            return "doctor-edit-profile";
        }

        Optional<Doctor> existingDoctorWithEmail = doctorService.findByEmail(updatedDoctor.getEmail());
        if (existingDoctorWithEmail.isPresent()
                && existingDoctorWithEmail.get().getId() != loggedInDoctor.getId()) {
            model.addAttribute("doctor", updatedDoctor);
            model.addAttribute("msg", "Email đã được sử dụng bởi tài khoản bác sĩ khác.");
            return "doctor-edit-profile";
        }

        loggedInDoctor.setUsername(updatedDoctor.getUsername());
        loggedInDoctor.setEmail(updatedDoctor.getEmail());
        loggedInDoctor.setSpecialization(updatedDoctor.getSpecialization());
        loggedInDoctor.setRoom(normalizeRoom(updatedDoctor.getRoom()));
        if (updatedDoctor.getPassword() != null && !updatedDoctor.getPassword().isBlank()) {
            loggedInDoctor.setPassword(updatedDoctor.getPassword());
        }

        String uploadError = saveDoctorPhoto(loggedInDoctor, profileImage);
        if (uploadError != null) {
            model.addAttribute("doctor", loggedInDoctor);
            model.addAttribute("msg", uploadError);
            return "doctor-edit-profile";
        }

        doctorService.updateDoctor(loggedInDoctor);
        session.setAttribute("loggedInDoctor", loggedInDoctor);
        session.setAttribute("msg", "Cập nhật thông tin bác sĩ thành công.");

        return "redirect:/doctor/profile";
    }

    @GetMapping("/photo/{filename:.+}")
    @ResponseBody
    public ResponseEntity<Resource> getDoctorPhoto(@PathVariable String filename) {
        if (filename == null || filename.isBlank() || filename.contains("..") || filename.contains("/") || filename.contains("\\")) {
            return ResponseEntity.badRequest().build();
        }

        try {
            Path uploadRoot = DOCTOR_UPLOAD_DIR.toAbsolutePath().normalize();
            Path filePath = uploadRoot.resolve(filename).normalize();
            if (!filePath.startsWith(uploadRoot) || !Files.exists(filePath) || !Files.isRegularFile(filePath)) {
                return ResponseEntity.notFound().build();
            }

            Resource resource = new UrlResource(filePath.toUri());
            MediaType mediaType = MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS))
                    .contentType(mediaType)
                    .body(resource);
        } catch (MalformedURLException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/appointments/call/{id}")
    public String callPatient(@PathVariable Long id,
                              HttpSession session,
                              RedirectAttributes redirectAttributes) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");

        if (loggedInDoctor == null) {
            return "redirect:/login";
        }
        if (!isActiveDoctor(loggedInDoctor, session)) {
            return "redirect:/login";
        }

        Map<String, Object> result = processCallPatient(id, loggedInDoctor);
        redirectAttributes.addFlashAttribute("msg", result.get("message"));
        return "redirect:/doctor/dashboard";
    }

    @PostMapping("/appointments/call/{id}/json")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> callPatientJson(@PathVariable Long id, HttpSession session) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");
        if (loggedInDoctor == null || !isActiveDoctor(loggedInDoctor, session)) {
            Map<String, Object> unauthorized = new HashMap<>();
            unauthorized.put("success", false);
            unauthorized.put("message", "Phiên đăng nhập đã hết hạn.");
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(unauthorized);
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(processCallPatient(id, loggedInDoctor));
    }

    @PostMapping("/appointments/delete/{id}")
    public String deleteAppointment(@PathVariable int id, HttpSession session) {
        Doctor loggedInDoctor = (Doctor) session.getAttribute("loggedInDoctor");

        if (loggedInDoctor == null) {
            return "redirect:/login";
        }
        if (!isActiveDoctor(loggedInDoctor, session)) {
            return "redirect:/login";
        }

        appointmentRepository.deleteById((long) id);
        return "redirect:/doctor/dashboard";
    }

    @GetMapping("/logout")
    public String doctorLogout(HttpSession session) {
        session.removeAttribute("loggedInDoctor");
        session.invalidate();
        return "redirect:/login";
    }

    private boolean isActiveDoctor(Doctor doctor, HttpSession session) {
        if (doctor.getEmploymentStatus() == DoctorEmploymentStatus.DANG_HOAT_DONG) {
            return true;
        }
        session.removeAttribute("loggedInDoctor");
        session.setAttribute("msg", "Tài khoản của bạn hiện không hoạt động. Vui lòng liên hệ quản trị viên.");
        return false;
    }

    private boolean isStatus(String status, String expected) {
        if (status == null || expected == null) {
            return false;
        }
        return status.trim().equalsIgnoreCase(expected);
    }

    private void populateDoctorReviewSummary(Model model, Doctor doctor) {
        Double averageRatingRaw = reviewRepository.findAverageRatingByDoctorId(doctor.getId());
        double averageRating = averageRatingRaw == null ? 0.0 : Math.round(averageRatingRaw * 10.0) / 10.0;
        long totalReviews = reviewRepository.countByDoctorId(doctor.getId());
        List<Review> recentReviews = reviewRepository.findTop5ByDoctorIdOrderByCreatedAtDesc(doctor.getId());

        model.addAttribute("averageRating", averageRating);
        model.addAttribute("totalReviews", totalReviews);
        model.addAttribute("recentReviews", recentReviews);
    }

    private String normalizeRoom(String room) {
        if (room == null || room.isBlank()) {
            return "Phòng chưa cập nhật";
        }
        return room.trim();
    }

    private void transferSessionMessage(HttpSession session, Model model) {
        Object msg = session.getAttribute("msg");
        if (msg != null) {
            model.addAttribute("msg", msg.toString());
            session.removeAttribute("msg");
        }
    }

    private String saveDoctorPhoto(Doctor doctor, MultipartFile profileImage) {
        if (doctor == null || profileImage == null || profileImage.isEmpty()) {
            return null;
        }

        if (profileImage.getSize() > MAX_IMAGE_SIZE_BYTES) {
            return "Ảnh vượt quá dung lượng cho phép (tối đa 3MB).";
        }

        String contentType = profileImage.getContentType();
        if (contentType == null
                || !ALLOWED_IMAGE_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            return "Chỉ chấp nhận ảnh JPG, PNG hoặc WEBP.";
        }

        String extension = resolveExtension(profileImage.getOriginalFilename(), contentType);
        if (extension == null) {
            return "Định dạng tệp ảnh không hợp lệ.";
        }

        try {
            Files.createDirectories(DOCTOR_UPLOAD_DIR);

            String fileName = "doctor-" + doctor.getId() + "-" + System.currentTimeMillis() + extension;
            Path targetPath = DOCTOR_UPLOAD_DIR.resolve(fileName).normalize();

            try (InputStream inputStream = profileImage.getInputStream()) {
                Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }

            deleteDoctorPhotoIfExists(doctor.getPhotoFilename());
            doctor.setPhotoFilename(fileName);
            return null;
        } catch (IOException ex) {
            return "Không thể lưu ảnh lúc này. Vui lòng thử lại.";
        }
    }

    private void deleteDoctorPhotoIfExists(String oldFilename) {
        if (oldFilename == null || oldFilename.isBlank()) {
            return;
        }
        if (oldFilename.contains("..") || oldFilename.contains("/") || oldFilename.contains("\\")) {
            return;
        }
        try {
            Path oldFile = DOCTOR_UPLOAD_DIR.resolve(oldFilename).normalize();
            Files.deleteIfExists(oldFile);
        } catch (IOException ignored) {
        }
    }

    private String resolveExtension(String originalFileName, String contentType) {
        if (originalFileName != null && !originalFileName.isBlank()) {
            String lowerName = originalFileName.trim().toLowerCase(Locale.ROOT);
            for (String extension : ALLOWED_IMAGE_EXTENSIONS) {
                if (lowerName.endsWith(extension)) {
                    return extension;
                }
            }
        }

        if (contentType == null) {
            return null;
        }

        return switch (contentType.toLowerCase(Locale.ROOT)) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> null;
        };
    }

    private Map<String, Object> processCallPatient(Long appointmentId, Doctor loggedInDoctor) {
        Map<String, Object> response = new HashMap<>();

        Optional<Appointment> appointmentOpt = appointmentRepository.findById(appointmentId);
        if (appointmentOpt.isEmpty()) {
            response.put("success", false);
            response.put("message", "Không tìm thấy lịch hẹn để gọi bệnh nhân.");
            return response;
        }

        Appointment appointment = appointmentOpt.get();
        if (appointment.getDoctor() == null || appointment.getDoctor().getId() != loggedInDoctor.getId()) {
            response.put("success", false);
            response.put("message", "Bạn không có quyền thao tác với lịch hẹn này.");
            return response;
        }
        if (appointment.getUser() == null) {
            response.put("success", false);
            response.put("message", "Lịch hẹn không có thông tin bệnh nhân.");
            return response;
        }
        if (appointment.getStatus() != null
                && (appointment.getStatus().equalsIgnoreCase("Completed")
                || appointment.getStatus().equalsIgnoreCase("Cancelled"))) {
            response.put("success", false);
            response.put("message", "Không thể gọi bệnh nhân với lịch hẹn đã hoàn thành hoặc đã hủy.");
            return response;
        }

        String roomName = loggedInDoctor.getRoom();
        if (roomName == null || roomName.isBlank()) {
            roomName = "phòng khám của bác sĩ";
        }

        String message = "Đã đến lượt của bạn vào khám với BS. "
                + loggedInDoctor.getUsername()
                + ". Vui lòng đến "
                + roomName
                + ".";

        appointment.setCalled(true);
        appointment.setCallAcknowledged(false);
        appointment.setCalledAt(LocalDateTime.now());
        appointment.setCallMessage(message);
        appointmentRepository.save(appointment);

        response.put("success", true);
        response.put("message", "Đã gọi bệnh nhân " + appointment.getUser().getFullName() + " đến " + roomName + ".");
        return response;
    }
}
