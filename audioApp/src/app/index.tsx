/** "/" route: login ho to home, warna login. */
import { Redirect } from "expo-router";
import { useSelector } from "react-redux";
import { AppState } from "@/store";

/** Redirect component. */
export default function Index() {
  const authToken = useSelector((state: AppState) => state.auth);

  if (authToken?.accessToken) {
    return <Redirect href="/(authenticated)/(tabs)/home" />;
  }

  return <Redirect href="/login" />;
}

