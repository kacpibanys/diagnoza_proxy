package com.github.kacpibanys.diagnozaproxy;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "visits")
public class Visit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String doctorName;
    @Column(nullable = false)
    private LocalDateTime startsAt;
    private String patientName;

    public boolean isFree() {
        return patientName == null;
    }

    public void book(String patientName) {
        this.patientName = patientName;
    }

    public void moveTo(LocalDateTime startsAt) {
        this.startsAt = startsAt;
    }
}