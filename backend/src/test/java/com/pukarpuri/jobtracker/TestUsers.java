package com.pukarpuri.jobtracker;

import com.pukarpuri.jobtracker.user.AppUserPrincipal;
import com.pukarpuri.jobtracker.user.User;
import com.pukarpuri.jobtracker.user.UserRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Test helpers for creating users and MockMvc clients that act as them. */
public final class TestUsers {

    private TestUsers() {
    }

    public static AppUserPrincipal create(UserRepository users, String email) {
        return AppUserPrincipal.from(users.save(new User(email, "{noop}unused", "Test User")));
    }

    /** A client where every request is signed in as the given user and carries a valid CSRF token. */
    public static MockMvc mvcAs(WebApplicationContext context, AppUserPrincipal principal) {
        return MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .defaultRequest(get("/").with(user(principal)).with(csrf()))
                .build();
    }

    /** A client with the full security filter chain and no user: requests must sign in themselves. */
    public static MockMvc anonymousMvc(WebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
}
