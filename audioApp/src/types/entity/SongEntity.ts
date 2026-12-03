/** Song ka data shape (server se jaisa aata hai). */
export interface Song {
  id: string;
  title: string;
  artistName: string;
  duration?: number;
  songKey?: string;
  imageKey?: string;
  videoKey?: string;
  fullVideoKey?: string;
  isFeatured?: boolean;
  language?: string;
  genre?: string;
  album?: string;
  lrclibId?: string;
  status?: string;
  jobId?: string;
  totalStreams?: number;
  createdAt?: string;
  tempo?: number;
  danceability?: number;
  energy?: number;
  valence?: number;
  acousticness?: number;
  instrumentalness?: number;
  /** Sirf search me: lyrics se match hua ho to Algolia ka lyrics snippet (<em> tags ke saath). */
  lyricsMatch?: string;
}
