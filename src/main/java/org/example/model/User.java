package org.example.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Данные пользователя
 */
public class User {
    private final String displayName;
    private final String email;

    @JsonCreator
    public User(@JsonProperty("displayName") String displayName, @JsonProperty("email") String email) {
        this.displayName = displayName;
        this.email = email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getEmail() {
        return email;
    }
}
