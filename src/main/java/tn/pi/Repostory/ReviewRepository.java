package tn.pi.Repostory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.pi.entities.Review;

import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends JpaRepository<Review, Long> {
    Optional<Review> findByAppointmentId(Long appointmentId);

    List<Review> findByUserId(Long userId);

    List<Review> findTop5ByDoctorIdOrderByCreatedAtDesc(Integer doctorId);

    List<Review> findByDoctorIdOrderByCreatedAtDesc(Integer doctorId);

    long countByDoctorId(Integer doctorId);

    @Query("SELECT AVG(r.rating) FROM Review r WHERE r.doctor.id = :doctorId")
    Double findAverageRatingByDoctorId(@Param("doctorId") Integer doctorId);
}
