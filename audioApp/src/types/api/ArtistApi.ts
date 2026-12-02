/** Artist API ke request / response types. */
export interface ArtistFollowStatus {
  artistId: string;
  artistName: string;
  followersCount: number;
  isFollowing: boolean;
}
