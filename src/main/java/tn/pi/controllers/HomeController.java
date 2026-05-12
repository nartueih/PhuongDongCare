package tn.pi.controllers;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tn.pi.Repostory.AppointmentRepository;
import tn.pi.Repostory.DoctorRepository;
import tn.pi.Repostory.ReviewRepository;
import tn.pi.Services.UserService;
import tn.pi.entities.AppRole;
import tn.pi.entities.Appointment;
import tn.pi.entities.Doctor;
import tn.pi.entities.DoctorEmploymentStatus;
import tn.pi.entities.Review;
import tn.pi.entities.User;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/")
public class HomeController {

    private final UserService userService;
    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;
    private final ReviewRepository reviewRepository;

    private static final String ADMIN_EMAIL = "admin@gmail.com";
    private static final String ADMIN_PASSWORD = "admin123";

    @Autowired
    public HomeController(UserService userService,
                          AppointmentRepository appointmentRepository,
                          DoctorRepository doctorRepository,
                          ReviewRepository reviewRepository) {
        this.userService = userService;
        this.appointmentRepository = appointmentRepository;
        this.doctorRepository = doctorRepository;
        this.reviewRepository = reviewRepository;
    }

    @GetMapping
    public String home() {
        return "index";
    }

    @GetMapping("/login")
    public String login(HttpSession session, Model model) {
        String msg = (String) session.getAttribute("msg");
        if (msg != null) {
            model.addAttribute("msg", msg);
            session.removeAttribute("msg");
        }
        return "login";
    }

    @GetMapping("/register")
    public String register(Model model, HttpSession session) {
        model.addAttribute("user", new User());

        String msg = (String) session.getAttribute("msg");
        if (msg != null) {
            model.addAttribute("msg", msg);
            session.removeAttribute("msg");
        }

        return "register";
    }

    @PostMapping("/createUser")
    public String createUser(@Valid @ModelAttribute("user") User user,
                             BindingResult result,
                             HttpSession session) {
        if (result.hasErrors()) {
            return "register";
        }

        boolean emailExists = userService.checkEmail(user.getEmail());
        if (emailExists) {
            session.setAttribute("msg", "Email đã tồn tại.");
            return "redirect:/register";
        }

        user.setRole(AppRole.PATIENT);
        User savedUser = userService.createUser(user);
        if (savedUser != null) {
            session.setAttribute("msg", "Đăng ký thành công. Vui lòng đăng nhập.");
            return "redirect:/login";
        } else {
            session.setAttribute("msg", "Đăng ký thất bại.");
            return "redirect:/register";
        }
    }

    @PostMapping("/signin")
    public String loginUser(@RequestParam String email,
                            @RequestParam String password,
                            HttpSession session) {
        session.removeAttribute("loggedInUser");
        session.removeAttribute("loggedInDoctor");
        session.removeAttribute("loggedInRole");

        if (ADMIN_EMAIL.equals(email)) {
            if (ADMIN_PASSWORD.equals(password)) {
                User adminUser = new User();
                adminUser.setFullName("Admin");
                adminUser.setEmail(ADMIN_EMAIL);
                adminUser.setRole(AppRole.ADMIN);
                session.setAttribute("loggedInUser", adminUser);
                session.setAttribute("loggedInRole", AppRole.ADMIN.name());
                return "redirect:/admin/dashboard";
            } else {
                session.setAttribute("msg", "Email hoặc mật khẩu không đúng.");
                return "redirect:/login";
            }
        }

        Optional<Doctor> doctorOptional = doctorRepository.findByEmail(email);
        if (doctorOptional.isPresent()) {
            Doctor doctor = doctorOptional.get();
            if (doctor.getPassword().equals(password)) {
                DoctorEmploymentStatus status = doctor.getEmploymentStatus();
                if (status == null || status == DoctorEmploymentStatus.CHO_DUYET) {
                    session.setAttribute("msg", "Tài khoản bác sĩ đang chờ duyệt.");
                    return "redirect:/login";
                }
                if (status == DoctorEmploymentStatus.NGHI_VIEC) {
                    session.setAttribute("msg", "Tài khoản bác sĩ đã nghỉ việc.");
                    return "redirect:/login";
                }

                session.setAttribute("loggedInDoctor", doctor);
                session.setAttribute("loggedInRole", AppRole.DOCTOR.name());
                return "redirect:/doctor/dashboard";
            }
        }

        Optional<User> userOptional = userService.findByEmail(email);
        if (userOptional.isPresent()) {
            User user = userOptional.get();

            if (user.getPassword().equals(password)) {
                session.setAttribute("loggedInUser", user);
                AppRole role = user.getRole() == null ? AppRole.PATIENT : user.getRole();
                session.setAttribute("loggedInRole", role.name());

                if (role == AppRole.ADMIN) {
                    return "redirect:/admin/dashboard";
                }
                if (role == AppRole.DOCTOR) {
                    session.setAttribute("msg", "Tài khoản này thuộc vai trò bác sĩ. Vui lòng đăng nhập bằng tài khoản bác sĩ.");
                    return "redirect:/login";
                }
                return "redirect:/dashboard";
            }
        }

        session.setAttribute("msg", "Email hoặc mật khẩu không đúng.");
        return "redirect:/login";
    }

    @GetMapping("/dashboard")
    public String showDashboard(Model model, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");

        if (loggedInUser == null) {
            return "redirect:/login";
        }

        String msg = (String) session.getAttribute("msg");
        if (msg != null) {
            model.addAttribute("msg", msg);
            session.removeAttribute("msg");
        }

        List<Appointment> appointments = appointmentRepository.findByUser(loggedInUser);
        List<Review> userReviews = reviewRepository.findByUserId(loggedInUser.getId());
        List<Long> reviewedAppointmentIds = userReviews.stream()
                .map(review -> review.getAppointment() != null ? review.getAppointment().getId() : null)
                .filter(id -> id != null)
                .toList();

        List<Appointment> callNotifications = appointments.stream()
                .filter(appointment -> Boolean.TRUE.equals(appointment.getCalled()))
                .filter(appointment -> !Boolean.TRUE.equals(appointment.getCallAcknowledged()))
                .sorted(Comparator.comparing(Appointment::getCalledAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        LocalDate today = LocalDate.now();
        long todayAppointments = appointments.stream()
                .filter(appointment -> today.equals(appointment.getDate()))
                .count();
        long pendingAppointments = appointments.stream()
                .filter(appointment -> appointment.getStatus() != null
                        && appointment.getStatus().equalsIgnoreCase("pending"))
                .count();
        long completedAppointments = appointments.stream()
                .filter(appointment -> appointment.getStatus() != null
                        && appointment.getStatus().equalsIgnoreCase("completed"))
                .count();
        long unreadResultNotifications = appointments.stream()
                .filter(appointment -> appointment.getResultReadyAt() != null
                        && !Boolean.TRUE.equals(appointment.getResultAcknowledged()))
                .count();

        List<Doctor> doctors = doctorRepository.findAll();
        model.addAttribute("appointments", appointments);
        model.addAttribute("callNotifications", callNotifications);
        model.addAttribute("doctors", doctors);
        model.addAttribute("user", loggedInUser);
        model.addAttribute("reviewedAppointmentIds", reviewedAppointmentIds);
        model.addAttribute("todayAppointments", todayAppointments);
        model.addAttribute("pendingAppointments", pendingAppointments);
        model.addAttribute("completedAppointments", completedAppointments);
        model.addAttribute("unreadResultNotifications", unreadResultNotifications);
        return "dashboard";
    }

    @GetMapping("/admin/dashboard")
    public String showAdminDashboard(Model model, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");

        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        List<User> users = userService.getAllUsers();
        List<Doctor> doctors = doctorRepository.findAll();
        List<Appointment> allAppointments = appointmentRepository.findAll();

        LocalDate today = LocalDate.now();
        LocalDate fromDate = today.minusDays(6);

        Map<LocalDate, Long> dailyAppointmentMap = new LinkedHashMap<>();
        for (int day = 0; day < 7; day++) {
            dailyAppointmentMap.put(fromDate.plusDays(day), 0L);
        }
        for (Appointment appointment : allAppointments) {
            LocalDate appointmentDate = appointment.getDate();
            if (appointmentDate != null
                    && !appointmentDate.isBefore(fromDate)
                    && !appointmentDate.isAfter(today)) {
                dailyAppointmentMap.computeIfPresent(
                        appointmentDate,
                        (date, count) -> count + 1
                );
            }
        }

        DateTimeFormatter dayFormatter = DateTimeFormatter.ofPattern("dd/MM");
        List<String> dailyLabels = dailyAppointmentMap.keySet().stream()
                .map(date -> date.format(dayFormatter))
                .toList();
        List<Long> dailyCounts = dailyAppointmentMap.values().stream().toList();

        Map<String, Long> appointmentStatusMap = allAppointments.stream()
                .map(Appointment::getStatus)
                .map(this::normalizeAppointmentStatus)
                .collect(Collectors.groupingBy(
                        status -> status,
                        LinkedHashMap::new,
                        Collectors.counting()
                ));

        if (appointmentStatusMap.isEmpty()) {
            appointmentStatusMap.put("CHUA_CO_DU_LIEU", 0L);
        }

        List<String> appointmentStatusLabels = appointmentStatusMap.keySet().stream()
                .map(this::toAppointmentStatusLabel)
                .toList();
        List<Long> appointmentStatusCounts = appointmentStatusMap.values().stream().toList();

        Map<DoctorEmploymentStatus, Long> doctorStatusMap = doctors.stream()
                .map(doctor -> doctor.getEmploymentStatus() == null
                        ? DoctorEmploymentStatus.CHO_DUYET
                        : doctor.getEmploymentStatus())
                .collect(Collectors.groupingBy(
                        status -> status,
                        () -> new EnumMap<>(DoctorEmploymentStatus.class),
                        Collectors.counting()
                ));

        long waitingDoctors = doctorStatusMap.getOrDefault(DoctorEmploymentStatus.CHO_DUYET, 0L);
        long activeDoctors = doctorStatusMap.getOrDefault(DoctorEmploymentStatus.DANG_HOAT_DONG, 0L);
        long inactiveDoctors = doctorStatusMap.getOrDefault(DoctorEmploymentStatus.NGHI_VIEC, 0L);

        List<String> doctorStatusLabels = List.of("Chờ duyệt", "Đang hoạt động", "Nghỉ việc");
        List<Long> doctorStatusCounts = List.of(waitingDoctors, activeDoctors, inactiveDoctors);

        Map<String, Long> specializationMap = doctors.stream()
                .map(doctor -> {
                    String specialization = doctor.getSpecialization();
                    if (specialization == null || specialization.isBlank()) {
                        return "Chưa cập nhật";
                    }
                    return specialization.trim();
                })
                .collect(Collectors.groupingBy(
                        specialization -> specialization,
                        Collectors.counting()
                ));

        List<Map.Entry<String, Long>> topSpecializations = specializationMap.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(6)
                .toList();

        List<String> specializationLabels = topSpecializations.stream()
                .map(Map.Entry::getKey)
                .toList();
        List<Long> specializationCounts = topSpecializations.stream()
                .map(Map.Entry::getValue)
                .toList();

        if (specializationLabels.isEmpty()) {
            specializationLabels = List.of("Chưa có dữ liệu");
            specializationCounts = List.of(0L);
        }

        long todayAppointments = allAppointments.stream()
                .filter(appointment -> today.equals(appointment.getDate()))
                .count();

        List<Appointment> recentAppointments = allAppointments.stream()
                .sorted(
                        Comparator.comparing(Appointment::getDate,
                                        Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(Appointment::getTime,
                                        Comparator.nullsLast(Comparator.reverseOrder()))
                )
                .limit(8)
                .toList();

        model.addAttribute("appointments", allAppointments);
        model.addAttribute("doctors", doctors);
        model.addAttribute("recentAppointments", recentAppointments);
        model.addAttribute("totalUsers", users.size());
        model.addAttribute("totalDoctors", doctors.size());
        model.addAttribute("activeDoctors", activeDoctors);
        model.addAttribute("waitingDoctors", waitingDoctors);
        model.addAttribute("inactiveDoctors", inactiveDoctors);
        model.addAttribute("totalAppointments", allAppointments.size());
        model.addAttribute("todayAppointments", todayAppointments);
        model.addAttribute("navUsersCount", users.size());
        model.addAttribute("navDoctorsCount", doctors.size());
        model.addAttribute("navAppointmentsCount", allAppointments.size());
        model.addAttribute("navReviewsCount", reviewRepository.count());
        model.addAttribute("dailyLabels", dailyLabels);
        model.addAttribute("dailyCounts", dailyCounts);
        model.addAttribute("appointmentStatusLabels", appointmentStatusLabels);
        model.addAttribute("appointmentStatusCounts", appointmentStatusCounts);
        model.addAttribute("doctorStatusLabels", doctorStatusLabels);
        model.addAttribute("doctorStatusCounts", doctorStatusCounts);
        model.addAttribute("specializationLabels", specializationLabels);
        model.addAttribute("specializationCounts", specializationCounts);
        model.addAttribute("admin", loggedInUser);
        return "admin-dashboard";
    }

    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }

    private boolean hasAdminAccess(User user) {
        if (user == null) {
            return false;
        }
        return (user.getRole() == AppRole.ADMIN) || ADMIN_EMAIL.equals(user.getEmail());
    }

    private String normalizeAppointmentStatus(String status) {
        if (status == null || status.isBlank()) {
            return "CHUA_CAP_NHAT";
        }
        return status.trim().toUpperCase(Locale.ROOT);
    }

    private String toAppointmentStatusLabel(String status) {
        return switch (status) {
            case "PENDING" -> "Chờ xác nhận";
            case "CONFIRMED" -> "Đã xác nhận";
            case "COMPLETED" -> "Đã hoàn thành";
            case "CANCELLED" -> "Đã hủy";
            case "CHUA_CAP_NHAT" -> "Chưa cập nhật";
            case "CHUA_CO_DU_LIEU" -> "Chưa có dữ liệu";
            default -> status.substring(0, 1).toUpperCase(Locale.ROOT)
                    + status.substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    }
}
