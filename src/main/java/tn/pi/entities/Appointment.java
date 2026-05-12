package tn.pi.entities;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "appointments")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @OneToOne(mappedBy = "appointment", cascade = CascadeType.ALL, orphanRemoval = true)
    private Consultation consultation;

    @OneToOne(mappedBy = "appointment", cascade = CascadeType.ALL, orphanRemoval = true)
    private Review review;

    private LocalDate date;
    private LocalTime time;
    private String status;
    private Double price;
    private Boolean called = false;
    private Boolean callAcknowledged = false;
    private LocalDateTime calledAt;
    private Boolean resultAcknowledged = false;
    private LocalDateTime resultReadyAt;

    @Column(length = 500)
    private String callMessage;

    @Column(length = 500)
    private String resultMessage;

    public Appointment() {}

    public Appointment(Doctor doctor, User user, LocalDate date, LocalTime time, String status, Double price) {
        this.doctor = doctor;
        this.user = user;
        this.date = date;
        this.time = time;
        this.status = status;
        this.price = price;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Doctor getDoctor() {
        return doctor;
    }

    public void setDoctor(Doctor doctor) {
        this.doctor = doctor;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public LocalTime getTime() {
        return time;
    }

    public void setTime(LocalTime time) {
        this.time = time;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Double getPrice() {
        return price;
    }

    public void setPrice(Double price) {
        this.price = price;
    }

    public Boolean getCalled() {
        return called;
    }

    public void setCalled(Boolean called) {
        this.called = called;
    }

    public Boolean getCallAcknowledged() {
        return callAcknowledged;
    }

    public void setCallAcknowledged(Boolean callAcknowledged) {
        this.callAcknowledged = callAcknowledged;
    }

    public LocalDateTime getCalledAt() {
        return calledAt;
    }

    public void setCalledAt(LocalDateTime calledAt) {
        this.calledAt = calledAt;
    }

    public String getCallMessage() {
        return callMessage;
    }

    public void setCallMessage(String callMessage) {
        this.callMessage = callMessage;
    }

    public Boolean getResultAcknowledged() {
        return resultAcknowledged;
    }

    public void setResultAcknowledged(Boolean resultAcknowledged) {
        this.resultAcknowledged = resultAcknowledged;
    }

    public LocalDateTime getResultReadyAt() {
        return resultReadyAt;
    }

    public void setResultReadyAt(LocalDateTime resultReadyAt) {
        this.resultReadyAt = resultReadyAt;
    }

    public String getResultMessage() {
        return resultMessage;
    }

    public void setResultMessage(String resultMessage) {
        this.resultMessage = resultMessage;
    }

    public Review getReview() {
        return review;
    }

    public void setReview(Review review) {
        this.review = review;
    }


}
