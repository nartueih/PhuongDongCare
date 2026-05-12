package tn.pi.Repostory;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.pi.entities.Doctor;

import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {
    Optional<Doctor> findByEmail(String email);

    Doctor findByUsername(String username);

    List<Doctor> findBySpecializationContainingIgnoreCase(String specialization);

}
