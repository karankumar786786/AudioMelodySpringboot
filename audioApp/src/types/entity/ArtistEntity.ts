/** Artist ka data shape (server se jaisa aata hai). */
export interface Artist {
  id: string;
  name: string;
  dob?: string;
  coverImageKey?: string;
  followersCount?: number;
  createdAt?: string;
}
