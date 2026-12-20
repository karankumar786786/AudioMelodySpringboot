package me.one_org.melody.Dto.Controllers.Api;

import java.util.List;

/**
 * Radio (ek gaane jaise aur gaane) ka jawab: songs ki list + Recombee ka recommId + requestId
 * (recommId aur requestId wapas bhejne se exact recommendation attribution hota hai).
 */
public record RadioResponseDto(
    List<SongDto> songs,
    String recommId,
    String requestId
) {
    /** Backward-compatible 2-arg constructor. */
    public RadioResponseDto(List<SongDto> songs, String recommId) {
        this(songs, recommId, null);
    }
}
