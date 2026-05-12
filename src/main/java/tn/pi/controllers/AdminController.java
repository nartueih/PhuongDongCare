package tn.pi.controllers;

import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import tn.pi.Services.DoctorService;
import tn.pi.Services.UserService;
import tn.pi.Repostory.AppointmentRepository;
import tn.pi.Repostory.DoctorRepository;
import tn.pi.Repostory.ReviewRepository;
import tn.pi.entities.Appointment;
import tn.pi.entities.AppRole;
import tn.pi.entities.Doctor;
import tn.pi.entities.DoctorEmploymentStatus;
import tn.pi.entities.Review;
import tn.pi.entities.User;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private final UserService userService;
    private final DoctorService doctorService;
    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;
    private final ReviewRepository reviewRepository;

    // Hardcoded admin credentials
    private static final String ADMIN_EMAIL = "admin@gmail.com";
    private static final String ADMIN_PASSWORD = "admin123";

    @Autowired
    public AdminController(UserService userService, DoctorService doctorService,
                           AppointmentRepository appointmentRepository, DoctorRepository doctorRepository,
                           ReviewRepository reviewRepository) {
        this.userService = userService;
        this.doctorService = doctorService;
        this.appointmentRepository = appointmentRepository;
        this.doctorRepository = doctorRepository;
        this.reviewRepository = reviewRepository;
    }

    // ==================== USER MANAGEMENT ====================
    @GetMapping("/users")
    public String listUsers(Model model, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        List<User> users = userService.getAllUsers();
        populateAdminNavigationMetrics(model);
        model.addAttribute("users", users);
        model.addAttribute("admin", loggedInUser);
        return "admin-users";
    }

    @PostMapping("/users/delete")
    public String deleteUser(@RequestParam Long id, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        try {
            userService.deleteById(id);
        } catch (Exception e) {
            return "redirect:/admin/users?error=deleteFailed";
        }

        return "redirect:/admin/users?success=true";
    }
    // ==================== DOCTOR MANAGEMENT ====================
    @GetMapping("/doctors")
    public String listDoctors(Model model, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        List<Doctor> doctors = doctorRepository.findAll();
        populateAdminNavigationMetrics(model);
        model.addAttribute("doctors", doctors);
        model.addAttribute("admin", loggedInUser);
        return "admin-doctors";
    }

    @PostMapping("/doctors/delete")
    public String deleteDoctor(@RequestParam Long id, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        doctorRepository.deleteById(id);
        return "redirect:/admin/doctors";
    }

    @PostMapping("/doctors/status")
    public String updateDoctorStatus(@RequestParam Long id,
                                     @RequestParam DoctorEmploymentStatus status,
                                     HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        doctorRepository.findById(id).ifPresent(doctor -> {
            doctor.setEmploymentStatus(status);
            doctorRepository.save(doctor);
        });

        return "redirect:/admin/doctors";
    }

    // ==================== APPOINTMENT MANAGEMENT ====================
    @GetMapping("/appointments")
    public String listAppointments(Model model, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        List<Appointment> appointments = appointmentRepository.findAll();
        populateAdminNavigationMetrics(model);
        model.addAttribute("appointments", appointments);
        model.addAttribute("admin", loggedInUser);
        return "admin-appointments";
    }

    @PostMapping("/appointments/delete")
    public String deleteAppointment(@RequestParam Long id, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        appointmentRepository.deleteById(id);
        return "redirect:/admin/appointments";
    }

    // ==================== REVIEW MANAGEMENT ====================
    @GetMapping("/reviews")
    public String listDoctorRatings(Model model, HttpSession session) {
        return renderReviewManagementPage(null, model, session);
    }

    @GetMapping("/reviews/{doctorId}")
    public String listDoctorReviews(@PathVariable Long doctorId, Model model, HttpSession session) {
        return renderReviewManagementPage(doctorId, model, session);
    }

    // ==================== LOGOUT ====================
    @GetMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }

    private boolean hasAdminAccess(User user) {
        if (user == null) {
            return false;
        }
        return (user.getRole() == AppRole.ADMIN)
                || ADMIN_EMAIL.equals(user.getEmail());
    }

    private void populateAdminNavigationMetrics(Model model) {
        model.addAttribute("navUsersCount", userService.getAllUsers().size());
        model.addAttribute("navDoctorsCount", doctorRepository.count());
        model.addAttribute("navAppointmentsCount", appointmentRepository.count());
        model.addAttribute("navReviewsCount", reviewRepository.count());
    }

    private String renderReviewManagementPage(Long selectedDoctorId, Model model, HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null || !hasAdminAccess(loggedInUser)) {
            return "redirect:/login";
        }

        List<Doctor> doctors = doctorRepository.findAll();
        List<DoctorRatingSummary> doctorRatings = doctors.stream()
                .map(this::toDoctorRatingSummary)
                .sorted(Comparator.comparingDouble(DoctorRatingSummary::getAverageRating).reversed()
                        .thenComparing(Comparator.comparingLong(DoctorRatingSummary::getTotalReviews).reversed())
                        .thenComparing(DoctorRatingSummary::getDoctorName, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());

        Long effectiveDoctorId = selectedDoctorId;
        if (effectiveDoctorId == null && !doctorRatings.isEmpty()) {
            effectiveDoctorId = doctorRatings.get(0).getDoctorId();
        }

        Doctor selectedDoctor = null;
        List<Review> selectedDoctorReviews = List.of();
        long selectedDoctorReviewCount = 0L;
        double selectedDoctorAverageRating = 0.0;

        if (effectiveDoctorId != null) {
            Optional<Doctor> selectedDoctorOpt = doctorRepository.findById(effectiveDoctorId);
            if (selectedDoctorOpt.isPresent()) {
                selectedDoctor = selectedDoctorOpt.get();
                selectedDoctorReviews = reviewRepository.findByDoctorIdOrderByCreatedAtDesc(selectedDoctor.getId());
                selectedDoctorReviewCount = selectedDoctorReviews.size();
                selectedDoctorAverageRating = resolveAverageRating(selectedDoctor.getId());
            }
        }

        populateAdminNavigationMetrics(model);
        model.addAttribute("admin", loggedInUser);
        model.addAttribute("doctorRatings", doctorRatings);
        model.addAttribute("selectedDoctorId", effectiveDoctorId);
        model.addAttribute("selectedDoctor", selectedDoctor);
        model.addAttribute("selectedDoctorReviews", selectedDoctorReviews);
        model.addAttribute("selectedDoctorReviewCount", selectedDoctorReviewCount);
        model.addAttribute("selectedDoctorAverageRating", selectedDoctorAverageRating);
        return "admin-reviews";
    }

    private DoctorRatingSummary toDoctorRatingSummary(Doctor doctor) {
        double average = resolveAverageRating(doctor.getId());
        long total = reviewRepository.countByDoctorId(doctor.getId());
        String doctorName = doctor.getUsername() != null && !doctor.getUsername().isBlank()
                ? doctor.getUsername().trim()
                : "Bác sĩ #" + doctor.getId();
        String specialization = doctor.getSpecialization() != null && !doctor.getSpecialization().isBlank()
                ? doctor.getSpecialization().trim()
                : "Chưa cập nhật";

        return new DoctorRatingSummary((long) doctor.getId(), doctorName, specialization, average, total);
    }

    private double resolveAverageRating(Integer doctorId) {
        Double averageRaw = reviewRepository.findAverageRatingByDoctorId(doctorId);
        if (averageRaw == null) {
            return 0.0;
        }
        return Math.round(averageRaw * 10.0) / 10.0;
    }

    public static class DoctorRatingSummary {
        private final Long doctorId;
        private final String doctorName;
        private final String specialization;
        private final double averageRating;
        private final long totalReviews;

        public DoctorRatingSummary(Long doctorId,
                                   String doctorName,
                                   String specialization,
                                   double averageRating,
                                   long totalReviews) {
            this.doctorId = doctorId;
            this.doctorName = doctorName;
            this.specialization = specialization;
            this.averageRating = averageRating;
            this.totalReviews = totalReviews;
        }

        public Long getDoctorId() {
            return doctorId;
        }

        public String getDoctorName() {
            return doctorName;
        }

        public String getSpecialization() {
            return specialization;
        }

        public double getAverageRating() {
            return averageRating;
        }

        public long getTotalReviews() {
            return totalReviews;
        }
    }
}
