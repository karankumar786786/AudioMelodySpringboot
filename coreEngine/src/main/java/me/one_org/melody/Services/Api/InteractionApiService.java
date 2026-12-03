package me.one_org.melody.Services.Api;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.one_org.melody.Exceptions.BadRequestException;
import me.one_org.melody.Exceptions.ResourceNotFoundException;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Api.PaginationMetaDataDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Events.TelemetryEvents;
import me.one_org.melody.Repository.SongsRepository;
import me.one_org.melody.Repository.UsersRepository;
import me.one_org.melody.Services.General.PaginationMetaDataService;

/**
 * Favourites: jodna, hatana aur page by page list. Badlaav ka event (SongFavouriteEvent) outbox
 * se Kafka pe jaata hai. (Play/skip/search telemetry seedha Kafka pe jaati hai - TelemetryProducer.)
 *
 * Service = asli business logic. Controller isko call karta hai, ye repositories (DB), cache aur
 * bahar ki services (Recombee, Algolia) ko use karta hai.
 * @Transactional(readOnly = true) = by default sirf padhne wale DB transactions (thode fast);
 * jo methods data badalte hain un pe alag se @Transactional laga hai.
 * @Cacheable = result Redis me cache hota hai (RedisConfig dekho).
 */
@Service
@Slf4j
public class InteractionApiService {

    private final UsersRepository usersRepository;
    private final SongsRepository songsRepository;
    private final PaginationMetaDataService paginationMetaDataService;
    private final ApplicationEventPublisher eventPublisher;

    public InteractionApiService(UsersRepository usersRepository, SongsRepository songsRepository,
                                  PaginationMetaDataService paginationMetaDataService,
                                  ApplicationEventPublisher eventPublisher) {
        this.usersRepository = usersRepository;
        this.songsRepository = songsRepository;
        this.paginationMetaDataService = paginationMetaDataService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Favourite me jodo (user aur song hone chahiye, warna 404). Pehle se ho to kuch nahi.
     * Event bhejte hain taaki Recombee / Kafka ko pata chale.
     */
    @Transactional
    public void addFavourite(String userId, String songId) {
        if (songId == null || songId.isBlank()) {
            throw new BadRequestException("Song ID cannot be empty");
        }

        // Sirf "hai ya nahi" check - poore objects load nahi karte
        if (!songsRepository.existsById(songId)) {
            throw new ResourceNotFoundException("Song not found");
        }
        if (!usersRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found");
        }

        int inserted = usersRepository.addFavouriteSong(userId, songId);
        if (inserted > 0) {
            paginationMetaDataService.incrementStatus("UserFavourites_" + userId, null);
            eventPublisher.publishEvent(new TelemetryEvents.SongFavouriteEvent(userId, songId, true));
        }
    }

    /** Favourite se hatao aur event bhejo. */
    @Transactional
    public void removeFavourite(String userId, String songId) {
        if (songId == null || songId.isBlank()) return;

        int deleted = usersRepository.removeFavouriteSong(userId, songId);
        if (deleted > 0) {
            paginationMetaDataService.decrementStatus("UserFavourites_" + userId, null);
            eventPublisher.publishEvent(new TelemetryEvents.SongFavouriteEvent(userId, songId, false));
        } else if (!usersRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found");
        }
    }

    /** Favourite songs, page by page (har song pe isLiked = true). */
    @Transactional(readOnly = true)
    public List<SongDto> getFavouritesPaginated(String userId, int page, int size) {
        if (userId == null || userId.isBlank() || size <= 0 || page < 0) {
            return Collections.emptyList();
        }

        return usersRepository.findFavouriteSongsPaginated(userId, page, size).stream()
                .map(SongDto::fromEntity)
                .toList();
    }

    /** Kitne favourites hain. */
    public PaginationMetaDataDto getFavouritesPaginationMetaData(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        long count = usersRepository.countFavouriteSongs(userId);
        return new PaginationMetaDataDto(
                "meta_user_favourites_" + userId,
                "UserFavourites_" + userId,
                count,
                count,
                0L,
                0L,
                LocalDateTime.now()
        );
    }
}
