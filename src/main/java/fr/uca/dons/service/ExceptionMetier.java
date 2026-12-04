package fr.uca.dons.service;

public abstract class ExceptionMetier extends RuntimeException {
    protected ExceptionMetier(String message) {
        super(message);
    }
}
