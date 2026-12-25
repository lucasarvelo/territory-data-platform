package com.lucasarvelo.territory.api.error;

/** Domain exceptions mapped to consistent JSON errors by {@code ApiExceptionHandler}. */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    public static class BadRequestException extends RuntimeException {
        private final String error;

        public BadRequestException(String error, String message) {
            super(message);
            this.error = error;
        }

        public String error() {
            return error;
        }
    }

    public static class NotFoundException extends RuntimeException {
        private final String error;

        public NotFoundException(String error, String message) {
            super(message);
            this.error = error;
        }

        public String error() {
            return error;
        }
    }

    public static class ConflictException extends RuntimeException {
        private final String error;

        public ConflictException(String error, String message) {
            super(message);
            this.error = error;
        }

        public String error() {
            return error;
        }
    }

    public static class ForbiddenException extends RuntimeException {
        private final String error;

        public ForbiddenException(String error, String message) {
            super(message);
            this.error = error;
        }

        public String error() {
            return error;
        }
    }
}
