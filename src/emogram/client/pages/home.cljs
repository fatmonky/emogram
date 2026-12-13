(ns emogram.client.pages.home
  "The front page: what Emogram is, how a Project runs, and where to start."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.pages.retrogram :as retro]
            [emogram.client.router :refer [link]]
            [emogram.client.ui :as ui]
            [emogram.gram.retention :as retention]
            [promesa.core :as p]))

(def repo-url "https://github.com/fatmonky/emogram")

(defn image-url
  "The address of a file in public/images, with the content hash the server put on the page
  (data-images=\"name:hash …\") so it can be cached for good."
  [images name]
  (let [hash (some (fn [pair] (let [[n h] (.split pair ":")] (when (= n name) h)))
                   (.split (or images "") " "))]
    (str "/images/" name (when (seq hash) (str "?v=" hash)))))

(defonce ^:private images
  (some-> (.getElementById js/document "app") (.getAttribute "data-images")))

(defn- shot
  "A screenshot from public/images, sized up front so the page doesn't jump as it loads."
  [{:keys [src alt w h]}]
  [:img.shot {:src (image-url images src) :alt alt :width w :height h :loading "lazy"}])

(defn- retrogram-button
  "Opens the person's Retrogram for the year they most likely mean, starting it if they haven't."
  []
  (let [year (retro/suggested-year)
        [pending set-pending] (react/useState false)]
    [:button.btn {:type "button" :disabled pending
                  :on-click (fn []
                              (set-pending true)
                              ;; Starting one that exists already just opens it.
                              (p/let [{:keys [ok body]} (retro/start! year)]
                                (if ok (api/follow! body) (set-pending false))))}
     (str "Do your Retrogram for " year "!")]))

(defn- retro-signed-out
  "For someone not signed in: a button that asks them to sign in or create an account, and
  then takes them straight to their Retrogram."
  [researcher-signup]
  (let [year (retro/suggested-year)
        [open set-open] (react/useState false)]
    [:div.stack.retro-cta
     [:div [:button.btn.primary {:type "button" :aria-expanded open :aria-controls "retro-account"
                                 :on-click #(set-open not)}
            (str "Do your " year " retrospective!")]]
     (when open
       [:div.card.stack {:id "retro-account" :role "region" :aria-label "Start your Retrogram"}
        [:p (str "Your " year " Retrogram is yours alone: a Sticky for each moment that stood out, from January to December. ")
         (if researcher-signup
           "Sign in, or create a free account, and it opens straight away."
           "Sign in and it opens straight away.")]
        [:div.row
         (when researcher-signup [link {:href "/sign-up?then=retrogram" :class "btn primary"} "Create an account"])
         [link {:href "/sign-in?then=retrogram" :class (if researcher-signup "btn" "btn primary")} "Sign in"]]])]))

(defn- start-buttons []
  (let [{:keys [user researcher-signup]} @api/session]
    (cond
      (and user (:must-change-password user))
      [:div.row [link {:href "/account/password" :class "btn primary"} "Choose your password"]]

      user
      [:div.row [link {:href (api/home-for user) :class "btn primary"}
                 (cond (not= "researcher" (:role user)) "Go to your Grams"
                       (:has-projects user) "Go to your Projects"
                       :else "Go to your Retrograms")]
       [retrogram-button]]

      :else
      [:<>
       [retro-signed-out researcher-signup]
       [:div.row
        (when researcher-signup [link {:href "/sign-up" :class "btn primary"} "Create an account"])
        [link {:href "/sign-in" :class "btn"} "Sign in"]
        [:a.btn.quiet {:href repo-url :target "_blank" :rel "noopener noreferrer"} "Source on GitHub ↗"]]])))

(def ^:private steps
  [{:n "1" :title "Set up a Project"
    :text "A Researcher writes one Primer (the prompt every Interviewee sees) and sends a single invite link. Each Interviewee makes their own account and sees only their own Gram."
    :img {:src "project.png" :w 1215 :h 938
          :alt "A Project page: its invite link, two Interviewees whose Grams are done, and the Primer"}}
   {:n "2" :title "Interviewees chart how they felt"
    :text "On their own time, each Interviewee picks where their story starts, adds a Sticky for each moment that stood out, and places it as high or as low as it felt. A pin marks each moment, and a curve can join them up. It saves as they go; they press \"I'm done\" when it's finished."
    :img {:src "researcher-gram-view.png" :w 1360 :h 923
          :alt "One Interviewee's Gram: five Stickies placed above and below the line, from their start to now"}}
   {:n "3" :title "See the shared highs and lows"
    :text "The Overlay lays every completed Gram over the others, each stretched from that person's own start to now. Yellow marks where enough people were close together; click it to read the Stickies behind it."
    :img {:src "overlay-high-point.png" :w 1258 :h 823
          :alt "The Overlay with a shared high point selected, listing both Interviewees' Stickies there"}}])

(def ^:private features
  [["Your year in a Retrogram" "Anyone with an account can chart their own year, from January to December, with a line for each month. Nobody else sees it."]
   ["Your own pace" "No live session or interviewer in the room: Interviewees come back to their Gram as often as they like."]
   ["Private by design" "Researchers see a Gram only after its Interviewee presses \"I'm done\", and only in their own Projects. Interviewees see nobody's Gram but their own."]
   [(str "Deleted after " retention/days " days") (str "Each Project, with every Gram in it, deletes itself " retention/days " days after it's created. Everyone sees the countdown; the Researcher can restart it.")]
   ["Export anything" "Any Gram or the Overlay as PNG, JPG, SVG or PDF, with a version that replaces names with \"Interviewee 1, 2…\" for sharing with a client."]
   ["Colour the Stickies" "Researchers can colour individual Stickies to code themes as they read."]
   ["Run it yourself" "One Docker image (or one Java jar) plus Postgres, with nightly backups. Your data stays on your own server."]])

(defn home-page [{:keys [query]}]
  (ui/use-title nil)
  [ui/page {}
   (when (= "1" (:deleted query))
     [:p.notice {:role "status"} "Your account has been deleted."])
   [:section.hero
    [:div.stack
     [:p.eyebrow "Emotional seismograms"]
     [:h1.hero-title "See how a whole group felt, moment by moment"]
     [:p.lede "Emogram asks each person to chart how they felt over time: a note for every moment that stood out, placed as high or as low as it felt. Lay everyone's charts together and the shared highs and lows stand out."]
     [:p.muted "Made for researchers studying experiences like starting a new job, a programme or a service journey. Interviewees fill in their Gram at their own pace, on a laptop or a phone."]
     [start-buttons]
     [:p.small.muted "Joining a Project? Open the invite link your Researcher sent you."]
     [:p.small.muted "Or look back on your own year: any account can make a Retrogram, from January to December, that only you can see."]]
    [:figure.hero-shot
     [shot {:src "overlay-highlight.png" :w 848 :h 656
            :alt "The Overlay for an example Project: seven Grams, with yellow cells where at least four people were close, and the Stickies behind one highlight listed by person"}]
     [:figcaption.small.muted "An example Project: seven Grams in the Overlay, with one highlight opened."]]]

   [:section.stack
    [:h2 "How a Project runs"]
    (into [:ol.steps]
          (for [{:keys [n title text img]} steps]
            ^{:key n}
            [:li.step
             [:div.stack [:span.step-n n] [:h3 title] [:p text]]
             [shot img]]))]

   [:section.stack
    [:h2 "Share what you found"]
    [:p.muted "Exports match what's on screen. Tick \"Remove names\" before sending one to a client."]
    [:div.shots-2
     [:figure [shot {:src "export-overlay-names-removed.png" :w 2800 :h 1800 :alt "An exported Overlay of seven Grams, with names replaced by Interviewee 1 to 6"}]
      [:figcaption.small.muted "The Overlay, names removed"]]
     [:figure [shot {:src "export-my-gram.png" :w 2800 :h 1800 :alt "An exported Gram with its Primer and two Stickies"}]
      [:figcaption.small.muted "One Gram, with its Primer"]]]]

   [:section.stack
    [:h2 "What's in it"]
    (into [:div.features]
          (for [[title text] features]
            ^{:key title} [:div.card [:h3 title] [:p.muted text]]))]

   [:section.card.cta
    [:h2 "Open source"]
    [:p "Emogram is Clojure on the server and ClojureScript in the browser. The code, and how to run your own copy with Docker, are on GitHub."]
    [:div.row
     [:a.btn.primary {:href repo-url :target "_blank" :rel "noopener noreferrer"} "fatmonky/emogram on GitHub ↗"]
     (when (and (not (:user @api/session)) (:researcher-signup @api/session))
       [link {:href "/sign-up" :class "btn"} "Create an account"])]]])
