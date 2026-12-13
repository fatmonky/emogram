(ns emogram.server.server-test
  "The server's pure parts: passwords, JSON, cookies, routing, settings and migrations.
  The API against a real database is covered by the end-to-end tests."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [emogram.gram.doc :as doc]
            [emogram.gram.palette :as palette]
            [emogram.gram.retrogram :as retrogram]
            [emogram.server.auth :as auth]
            [emogram.server.db :as db]
            [emogram.server.env :as env]
            [emogram.server.http :as http]
            [emogram.server.json :as json]
            [emogram.server.main :as main]
            [emogram.server.migrate :as migrate]
            [emogram.server.password :as password])
  (:import (java.sql Timestamp)
           (java.time Instant)
           (java.util UUID)))

(deftest passwords
  (testing "a hash made by the first version of Emogram (@node-rs/argon2) still verifies"
    (let [from-node "$argon2id$v=19$m=19456,t=2,p=1$KM9ZX0TAH9BeKzIBsm+DxQ$ao2YI5FdMOVt+F7k6DOJiSs4AKhdub6WLlyxW4QQ8Gg"]
      (is (password/verify from-node "correct horse battery"))
      (is (not (password/verify from-node "correct horse battery!")))))
  (testing "new hashes use the same settings, and verify"
    (let [h (password/hash-password "e2e-temporary-pass")]
      (is (str/starts-with? h "$argon2id$v=19$m=19456,t=2,p=1$"))
      (is (password/verify h "e2e-temporary-pass"))
      (is (not (password/verify h "e2e-temporary-pas")))
      (is (not= h (password/hash-password "e2e-temporary-pass")) "a fresh salt each time")))
  (testing "an unreadable hash is a wrong password, not an error"
    (is (false? (password/verify "" "x")))
    (is (false? (password/verify nil "x")))
    (is (false? (password/verify "$argon2id$v=19$m=19456,t=2,p=1$!!$!!" "x")))))

(deftest accounts
  (is (= "alex.tan" (auth/normalise-username "  Alex.Tan ")))
  (is (nil? (auth/normalise-username "ab")))
  (is (nil? (auth/normalise-username "no spaces")))
  (is (re-matches #"[a-z]+-[a-z]+-[a-z]+-[1-9]\d" (auth/temporary-password)))
  (is (= "/r" (auth/home-for {:role "researcher"})))
  (is (= "/g" (auth/home-for {:role "interviewee"}))))

(deftest json-on-the-wire
  (testing "kebab-case keywords become camelCase; string keys stay as they are"
    (is (= "{\"mustChangePassword\":true,\"stickyColors\":[[\"a-1\",\"blue\"]]}"
           (json/write {:must-change-password true :sticky-colors [["a-1" "blue"]]})))
    (is (= "{\"a-1\":\"blue\"}" (json/write {"a-1" "blue"}))))
  (testing "camelCase comes back as kebab-case keywords"
    (is (= {:start-label "x" :curve-on true :stickies [{:id "s1" :u 0.5}]}
           (json/read "{\"startLabel\":\"x\",\"curveOn\":true,\"stickies\":[{\"id\":\"s1\",\"u\":0.5}]}"))))
  (testing "times are written the way JavaScript writes dates"
    (let [t (Instant/parse "2026-11-30T01:02:03.456789Z")]
      (is (= "\"2026-11-30T01:02:03.456Z\"" (json/write t)))
      (is (= "\"2026-11-30T01:02:03.456Z\"" (json/write (Timestamp/from t))))))
  (testing "uuids are strings"
    (is (= "\"00000000-0000-0000-0000-000000000001\"" (json/write (UUID/fromString "00000000-0000-0000-0000-000000000001")))))
  (testing "an autosave read from JSON passes the same checks as in the browser"
    (let [body (json/read "{\"startLabel\":\"\",\"curveOn\":false,\"pinsOnly\":false,\"stickies\":[{\"id\":\"s1\",\"u\":0.25,\"v\":-0.5,\"text\":\"Hi\",\"w\":170,\"h\":60,\"ox\":0,\"oy\":-40,\"hidden\":false,\"z\":3}]}")]
      (is (= 1 (count (:stickies (doc/parse-doc body)))))
      (is (nil? (doc/parse-doc (assoc-in body [:stickies 0 :u] 2)))))))

(deftest cookies-and-urls
  (is (= {"emogram_session" "abc-_123" "other" "x y"} (http/parse-cookies "emogram_session=abc-_123; other=x%20y")))
  (is (= "a+b" (http/decode-component "a+b")))
  (let [c (http/set-cookie "emogram_session" "tok" {:expires (Instant/parse "2026-12-30T10:00:00Z") :secure true})]
    (is (= "emogram_session=tok; Path=/; HttpOnly; SameSite=Lax; Expires=Wed, 30 Dec 2026 10:00:00 GMT; Secure" c)))
  (is (= "https://emogram.example" (http/origin {} "https://emogram.example/")))
  (is (= "http://localhost:3000" (http/origin {:headers {"host" "localhost:3000"}} nil))))

(deftest routing
  (let [routes [[:get "/api/projects/:id" :project] [:put "/api/grams/:project-id" :autosave]]]
    (is (= [:project {:id "abc"}] (main/match-route routes :get "/api/projects/abc")))
    (is (= [:autosave {:project-id "a b"}] (main/match-route routes :put "/api/grams/a%20b")))
    (is (nil? (main/match-route routes :post "/api/projects/abc")))
    (is (nil? (main/match-route routes :get "/api/projects/abc/extra")))))

(deftest settings
  (is (= {"A" "1" "B" "two words" "C" "x=y"}
         (env/parse-dotenv "# comment\nA=1\nB=\"two words\"\n\nC = x=y\n")))
  (is (= {:url "jdbc:postgresql://localhost:5432/emogram_dev?stringtype=unspecified" :user "me" :password "p@ss"}
         (db/jdbc-settings "postgres://me:p%40ss@localhost/emogram_dev")))
  (is (= "jdbc:postgresql://db.example:6543/emogram?sslmode=require&stringtype=unspecified"
         (:url (db/jdbc-settings "postgresql://u:p@db.example:6543/emogram?sslmode=require")))))

(deftest migrations
  (let [ms (migrate/migrations "drizzle")]
    (testing "every migration in the journal, in order"
      (is (= ["0000_init" "0001_sticky_colors" "0002_project_expiry" "0003_distinct_colours" "0004_retrograms"]
             (take 5 (map :tag ms))))
      (is (apply < (map :when ms))))
    (testing "the recorded hash is the SHA-256 of the file, as Drizzle recorded it"
      (is (every? #(re-matches #"[0-9a-f]{64}" (:hash %)) ms))
      (is (= 13 (count (:statements (first ms))))))))

(deftest interviewee-colours
  (testing "a new Interviewee gets the first colour nobody in the Project has"
    (is (= 0 (palette/free-index [])))
    (is (= 2 (palette/free-index [0 1 3])))
    (testing "even after someone left, so two people never share one while others are free"
      (is (= 1 (palette/free-index [0 3 3 3])))))
  (testing "once every colour is taken, the least used one"
    (is (= 2 (palette/free-index (concat (range 10) [0 1]))))))

(deftest retrogram-years
  (testing "the months split the year by their days, from 1 Jan (0) to 31 Dec (1)"
    (let [ms (retrogram/month-ticks 2026)]
      (is (= 12 (count ms)))
      (is (= ["Jan" 0 31/365] ((juxt :label :u0 :u1) (first ms))))
      (is (= 1 (:u1 (last ms))))
      (is (= (map :u1 (butlast ms)) (map :u0 (rest ms))))
      (testing "a leap year has a longer February"
        (is (= 60/366 (:u1 (second (retrogram/month-ticks 2028))))))))
  (testing "a Retrogram can be for this year or up to four before it"
    (is (= [2026 2025 2024 2023 2022] (retrogram/years 2026)))
    (is (retrogram/year-ok? 2022 2026))
    (is (not (retrogram/year-ok? 2021 2026)))
    (is (retrogram/year-ok? 2027 2026) "the person's clock may be in the new year already")
    (is (not (retrogram/year-ok? 2028 2026)))
    (is (not (retrogram/year-ok? "2026" 2026))))
  (testing "early in the year, the year just gone is the one people mean"
    (is (= 2025 (retrogram/default-year 2026 2)))
    (is (= 2026 (retrogram/default-year 2026 3)))
    (is (= 2026 (retrogram/default-year 2026 12)))))

(deftest static-file-caching
  (let [get-file (fn [uri & [query headers]]
                   (main/handle {:request-method :get :uri uri :query-string query :headers (or headers {})}))
        plain (get-file "/styles.css")
        etag (get-in plain [:headers "ETag"])
        v (second (re-find #"\"(.+)\"" etag))]
    (testing "the page links its files by content hash"
      (is (str/includes? (:body (get-file "/")) (str "href=\"/styles.css?v=" v "\"")))
      (is (re-find #"data-images=\"[^\"]*overlay-highlight\.png:[0-9a-f]{12}" (:body (get-file "/")))))
    (testing "a file asked for by its current hash is cached for good"
      (is (= "public, max-age=31536000, immutable" (get-in (get-file "/styles.css" (str "v=" v)) [:headers "Cache-Control"]))))
    (testing "without it, or with an old hash, it's checked each time"
      (is (= "no-cache" (get-in plain [:headers "Cache-Control"])))
      (is (= "no-cache" (get-in (get-file "/styles.css" "v=old") [:headers "Cache-Control"]))))
    (testing "a browser with the current copy gets 304 and no body"
      (let [r (get-file "/styles.css" nil {"if-none-match" etag})]
        (is (= 304 (:status r)))
        (is (= "" (:body r))))
      (is (= 200 (:status (get-file "/styles.css" nil {"if-none-match" "\"stale\""})))))
    (testing "versioned leaves paths it can't find alone"
      (is (= "/nope.css" (main/versioned "/nope.css"))))))
