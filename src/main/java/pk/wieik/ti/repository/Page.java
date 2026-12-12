package pk.wieik.ti.repository;

import java.util.List;

public record Page<T>(List<T> dane, int lacznie) {}
