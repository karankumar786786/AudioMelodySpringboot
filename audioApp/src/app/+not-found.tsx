/** 404 screen. */
import { Redirect } from "expo-router";

/** Galat route pe dikhne wali screen. */
export default function NotFoundScreen() {
  return <Redirect href="/" />;
}

