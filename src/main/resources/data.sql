-- Grafik na jeden dzień: dwa wolne terminy i jeden zajęty
INSERT INTO visits (doctor_name, starts_at, patient_name) VALUES
                                                              ('Anna Wrzos', TIMESTAMP '2030-03-04 09:00:00', NULL),
                                                              ('Anna Wrzos', TIMESTAMP '2030-03-04 09:30:00', 'Marta Lis'),
                                                              ('Tomasz Buk', TIMESTAMP '2030-03-04 10:00:00', NULL);
