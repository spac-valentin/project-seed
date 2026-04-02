package ro.vspac.rest;

import lombok.Builder;
import lombok.NonNull;

@Builder(toBuilder = true)
public record UserDto(
    @NonNull String email,
    long id,
    @NonNull String firstName,
    @NonNull String lastName,
    @NonNull String dateOfBirth,
    @NonNull String department,
    @NonNull String role,
    @NonNull String avatarInitials) {}
