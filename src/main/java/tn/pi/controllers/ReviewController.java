package tn.pi.controllers;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tn.pi.Repostory.AppointmentRepository;
import tn.pi.Repostory.ReviewRepository;
import tn.pi.entities.Appointment;
import tn.pi.entities.Review;
import tn.pi.entities.User;

import java.util.Optional;

@Controller
@RequestMapping("/reviews")
public class ReviewController {

    private final AppointmentRepository appointmentRepository;
    private final ReviewRepository reviewRepository;

    public ReviewController(AppointmentRepository appointmentRepository,
                            ReviewRepository reviewRepository) {
        this.appointmentRepository = appointmentRepository;
        this.reviewRepository = reviewRepository;
    }

    @PostMapping("/submit")
    public String submitReview(@RequestParam Long appointmentId,
                               @RequestParam Integer rating,
                               @RequestParam(required = false) String comment,
                               HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");
        if (loggedInUser == null) {
            return "redirect:/login";
        }
        if (loggedInUser.getId() == null) {
            session.setAttribute("msg", "Bạn không có quyền đánh giá lịch hẹn này.");
            return "redirect:/dashboard";
        }

        Optional<Appointment> appointmentOpt = appointmentRepository.findById(appointmentId);
        if (appointmentOpt.isEmpty()) {
            session.setAttribute("msg", "Không tìm thấy lịch hẹn để đánh giá.");
            return "redirect:/dashboard";
        }

        Appointment appointment = appointmentOpt.get();
        if (appointment.getUser() == null
                || appointment.getUser().getId() == null
                || !loggedInUser.getId().equals(appointment.getUser().getId())) {
            session.setAttribute("msg", "Bạn không có quyền đánh giá lịch hẹn này.");
            return "redirect:/dashboard";
        }

        if (appointment.getStatus() == null || !appointment.getStatus().equalsIgnoreCase("Completed")) {
            session.setAttribute("msg", "Chỉ có thể đánh giá khi lịch hẹn đã hoàn thành.");
            return "redirect:/dashboard";
        }

        if (appointment.getDoctor() == null) {
            session.setAttribute("msg", "Không tìm thấy thông tin bác sĩ cho lịch hẹn này.");
            return "redirect:/dashboard";
        }

        if (rating == null || rating < 1 || rating > 5) {
            session.setAttribute("msg", "Số sao đánh giá phải từ 1 đến 5.");
            return "redirect:/dashboard";
        }

        if (reviewRepository.findByAppointmentId(appointmentId).isPresent()) {
            session.setAttribute("msg", "Bạn đã đánh giá lịch hẹn này rồi.");
            return "redirect:/dashboard";
        }

        Review review = new Review();
        review.setAppointment(appointment);
        review.setDoctor(appointment.getDoctor());
        review.setUser(loggedInUser);
        review.setRating(rating);
        review.setComment(normalizeComment(comment));

        reviewRepository.save(review);
        session.setAttribute("msg", "Cảm ơn bạn đã đánh giá bác sĩ.");
        return "redirect:/dashboard";
    }

    private String normalizeComment(String comment) {
        if (comment == null) {
            return null;
        }
        String normalized = comment.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        return normalized.length() > 1000 ? normalized.substring(0, 1000) : normalized;
    }
}