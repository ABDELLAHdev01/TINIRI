package com.tiniri.mmo.character;

import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Pattern;

import com.tiniri.mmo.auth.TokenService;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@RestController
@RequestMapping("/api/characters")
public class CharacterController {

    private static final Pattern NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{2,15}$");

    public record CreateRequest(String name, String faction, String mastery) {
    }

    public record CharacterView(long id, String name, Faction faction, String factionName, Mastery mastery,
                                int level, long xp, String zoneId, int hp, int maxHp, int energy,
                                int maxEnergy, List<String> skills) {
    }

    private final CharacterRepository characters;
    private final TokenService tokens;

    public CharacterController(CharacterRepository characters, TokenService tokens) {
        this.characters = characters;
        this.tokens = tokens;
    }

    @GetMapping
    public Mono<List<CharacterView>> list(@RequestHeader(value = "Authorization", required = false) String auth) {
        return Mono.fromCallable(() -> {
            long accountId = requireAccount(auth);
            return characters.findByAccount(accountId).stream().map(this::view).toList();
        }).subscribeOn(Schedulers.boundedElastic());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<CharacterView> create(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @RequestBody CreateRequest body) {
        return Mono.fromCallable(() -> {
            long accountId = requireAccount(auth);
            String name = body.name() == null ? "" : body.name().trim();
            if (!NAME.matcher(name).matches()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Name must start with a letter and be 3-16 letters, digits or underscores");
            }
            Faction faction = parse(Faction.class, body.faction(), "faction");
            Mastery mastery = parse(Mastery.class, body.mastery(), "mastery");
            if (characters.countByAccount(accountId) >= CharacterRepository.MAX_CHARACTERS_PER_ACCOUNT) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Maximum of " + CharacterRepository.MAX_CHARACTERS_PER_ACCOUNT + " characters reached");
            }
            try {
                return view(characters.create(accountId, name, faction, mastery));
            } catch (DuplicateKeyException e) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Character name already taken");
            }
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private CharacterView view(CharacterRecord c) {
        return new CharacterView(c.id(), c.name(), c.faction(), c.faction().displayName(), c.mastery(),
                c.level(), c.xp(), c.zoneId(), c.hp(), c.maxHp(), c.energy(), c.maxEnergy(),
                characters.skillIds(c.id()));
    }

    private long requireAccount(String auth) {
        OptionalLong id = tokens.verifyHeader(auth);
        if (id.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing or invalid token");
        }
        return id.getAsLong();
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String field) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid " + field + ", expected one of " + List.of(type.getEnumConstants()));
        }
    }
}
