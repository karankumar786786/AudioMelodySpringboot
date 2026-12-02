/** User ka data shape (server se jaisa aata hai). */
export interface UserProfile{
    id: string;
    userName: string;
    email: string;
    status: string;
    role: string;
    createdAt: string;
}