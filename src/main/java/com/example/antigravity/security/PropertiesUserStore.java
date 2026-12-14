package com.example.antigravity.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/**
 * Loads user credentials and roles from a properties file (default: classpath:users.properties).
 * Expected keys:
 *   users.<username>.password=...
 *   users.<username>.role=...
 */
@Service
public class PropertiesUserStore implements UserDetailsService {

    private static final Logger log = LoggerFactory.getLogger(PropertiesUserStore.class);
    private static final String PREFIX = "users.";

    private final Map<String, UserAccount> accounts = new LinkedHashMap<>();
    private final Map<String, String> encodedPasswords = new LinkedHashMap<>();

    public PropertiesUserStore(
            ResourceLoader resourceLoader,
            PasswordEncoder passwordEncoder,
            @Value("${app.users.file:classpath:users.properties}") String usersFileLocation
    ) {
        loadUsers(resourceLoader, passwordEncoder, usersFileLocation);
    }

    private void loadUsers(
            ResourceLoader resourceLoader,
            PasswordEncoder passwordEncoder,
            String usersFileLocation
    ) {
        Resource resource = resourceLoader.getResource(usersFileLocation);
        Properties properties = new Properties();
        try (InputStream inputStream = resource.getInputStream()) {
            properties.load(inputStream);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load user configuration from " + usersFileLocation, ex);
        }

        Set<String> usernames = new LinkedHashSet<>();
        for (String key : properties.stringPropertyNames()) {
            if (key.startsWith(PREFIX)) {
                String remainder = key.substring(PREFIX.length());
                int dotIdx = remainder.indexOf('.');
                if (dotIdx > 0) {
                    usernames.add(remainder.substring(0, dotIdx));
                }
            }
        }

        for (String username : usernames) {
            String password = properties.getProperty(PREFIX + username + ".password");
            String role = properties.getProperty(PREFIX + username + ".role");
            if (password == null || role == null || role.isBlank()) {
                throw new IllegalStateException(
                        "Invalid user configuration for '" + username + "' in " + usersFileLocation
                );
            }
            String normalizedRole = role.trim().toLowerCase(Locale.ROOT);
            accounts.put(username, new UserAccount(username, password, normalizedRole));
            encodedPasswords.put(username, passwordEncoder.encode(password));
        }

        log.info("Loaded {} user(s) from {}: {}", accounts.size(), usersFileLocation, accounts.keySet());
    }

    public Optional<UserAccount> findAccount(String username) {
        return Optional.ofNullable(accounts.get(username));
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserAccount account = accounts.get(username);
        if (account == null) {
            throw new UsernameNotFoundException("User not found: " + username);
        }
        String springRole = "ROLE_" + account.role().toUpperCase(Locale.ROOT);
        return User.withUsername(account.username())
                .password(encodedPasswords.get(username))
                .authorities(List.of(new SimpleGrantedAuthority(springRole)))
                .build();
    }
}
