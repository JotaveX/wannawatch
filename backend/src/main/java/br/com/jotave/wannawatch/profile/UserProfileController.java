package br.com.jotave.wannawatch.profile;

import br.com.jotave.wannawatch.auth.AuthUser;
import br.com.jotave.wannawatch.profile.ProfileService.Activity;
import br.com.jotave.wannawatch.profile.ProfileService.Profile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Perfil de outras pessoas, pelo arroba. Só para quem está logado; o e-mail nunca vem. */
@RestController
@RequestMapping("/api/users/{username}")
@Tag(name = "Perfil")
public class UserProfileController {

    private final ProfileService profiles;

    public UserProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    @Operation(summary = "Perfil de uma pessoa: nome, favoritos e números (sem o e-mail)")
    public Profile get(@Parameter(hidden = true) AuthUser user, @PathVariable String username) {
        return profiles.get(username);
    }

    @GetMapping("/activity")
    @Operation(summary = "Curtidas por semana (últimas 12) e os últimos curtidos de uma pessoa")
    public Activity activity(@Parameter(hidden = true) AuthUser user, @PathVariable String username) {
        return profiles.activity(username);
    }
}
