package com.github.kacpibanys.diagnozaproxy;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VisitService {
    private final VisitRepository visitRepository;

    @Transactional(readOnly = true)
    public List<Visit> findAll() {
        return visitRepository.findAllByOrderByStartsAt();
    }

    // final, żeby nikt tej metody nie nadpisał
    @Transactional(readOnly = true)
    public final Visit findById(Long id) {
        return getVisit(id);
    }

    // recepcja zapisuje pacjenta: najpierw sprawdzenie, czy termin jest wolny, potem zapis
    @Transactional
    public Visit bookIfFree(Long id, String patientName) {
        if (!getVisit(id).isFree()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "visit " + id + " is booked");
        }
        return this.book(id, patientName);
    }

    @Transactional
    public Visit book(Long id, String patientName) {
        Visit visit = getVisit(id);
        visit.book(patientName);
        return visit;
    }

    @Transactional
    public Visit reschedule(Long id, LocalDateTime startsAt) {
        Visit visit = getVisit(id);
        applyReschedule(visit, startsAt);
        return visit;
    }

    private void applyReschedule(Visit visit, LocalDateTime startsAt) {
        visit.moveTo(startsAt);
    }

    private Visit getVisit(Long id) {
        return visitRepository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "visit " + id + " not found"));
    }
}