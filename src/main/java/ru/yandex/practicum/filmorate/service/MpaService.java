package ru.yandex.practicum.filmorate.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import ru.yandex.practicum.filmorate.exception.NotFoundException;
import ru.yandex.practicum.filmorate.model.Mpa;
import ru.yandex.practicum.filmorate.storage.mpa.MpaStorage;

import java.util.List;

@Slf4j
@Service
public class MpaService {

    private final MpaStorage mpaStorage;

    @Autowired
    public MpaService(MpaStorage mpaStorage) {
        this.mpaStorage = mpaStorage;
    }

    public List<Mpa> findAll() {
        log.info("Получение всех рейтингов MPA");
        return mpaStorage.findAll();
    }

    public Mpa findById(int id) {
        log.info("Получение рейтинга MPA с id={}", id);
        return mpaStorage.findById(id).orElseThrow(() -> {
            log.warn("Рейтинг MPA с id={} не найден", id);
            return new NotFoundException("Рейтинг MPA с id=" + id + " не найден");
        });
    }
}
