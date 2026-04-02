package ro.vspac.rest;

import lombok.NonNull;

public record CreateUserRequest(
    @NonNull String email,
    @NonNull String firstName,
    @NonNull String lastName,
    @NonNull String dateOfBirth,
    @NonNull String department,
    @NonNull String role) {}
