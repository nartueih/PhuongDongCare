package tn.pi.entities;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

@Entity
@Table(name = "doctors")
public class Doctor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    @NotBlank(message = "Username is required")
    @Column(unique = true)
    private String username;

    @Email(message = "Invalid email format")
    @NotBlank(message = "Email is required")
    @Column(unique = true)
    private String email;

    @NotBlank(message = "Password is required")
    private String password;

    @NotBlank(message = "Specialization is required")
    private String specialization;

    @Column(name = "room")
    private String room;

    @Column(name = "photo_filename")
    private String photoFilename;

    @Enumerated(EnumType.STRING)
    private DoctorEmploymentStatus employmentStatus = DoctorEmploymentStatus.CHO_DUYET;

    @Enumerated(EnumType.STRING)
    private AppRole role = AppRole.DOCTOR;

    public Doctor() {
    }

    public Doctor(String username, String email, String password, String specialization) {
        this.username = username;
        this.email = email;
        this.password = password;
        this.specialization = specialization;
    }

    // Getters et Setters
    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getSpecialization() {
        return specialization;
    }

    public void setSpecialization(String specialization) {
        this.specialization = specialization;
    }

    public String getRoom() {
        return room;
    }

    public void setRoom(String room) {
        this.room = room;
    }

    public String getPhotoFilename() {
        return photoFilename;
    }

    public void setPhotoFilename(String photoFilename) {
        this.photoFilename = photoFilename;
    }

    public DoctorEmploymentStatus getEmploymentStatus() {
        return employmentStatus;
    }

    public void setEmploymentStatus(DoctorEmploymentStatus employmentStatus) {
        this.employmentStatus = employmentStatus;
    }

    public AppRole getRole() {
        return role;
    }

    public void setRole(AppRole role) {
        this.role = role;
    }

    @PrePersist
    public void prePersist() {
        if (this.employmentStatus == null) {
            this.employmentStatus = DoctorEmploymentStatus.CHO_DUYET;
        }
        if (this.role == null) {
            this.role = AppRole.DOCTOR;
        }
    }
}
