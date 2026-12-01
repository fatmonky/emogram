(ns emogram.client.ui
  "Pieces shared by every page."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.router :as router :refer [link]]
            [emogram.gram.retention :as retention]
            [promesa.core :as p]))

(defn use-title
  "Sets the browser tab's title, like \"Sign in · Emogram\"."
  [title]
  (react/useEffect (fn [] (set! (.-title js/document) (if title (str title " · Emogram") "Emogram")) js/undefined)
                   #js [title]))

(defn use-redirect
  "Goes to `href` (replacing this page in history) when it's set."
  [href]
  (react/useEffect (fn [] (when href (router/navigate! href {:replace true})) js/undefined) #js [href]))

(defn top-bar []
  (let [{:keys [user]} @api/session
        [pending set-pending] (react/useState false)]
    [:header.topbar
     [link {:href "/" :class "brand"} "Emogram"]
     (when user
       [:div.who
        [:span (:display-name user) " " [:span.small "(" (if (= "researcher" (:role user)) "Researcher" "Interviewee") ")"]]
        (when (and (= "researcher" (:role user)) (not (:must-change-password user)))
          [link {:href "/r" :class "btn quiet small"
                 :aria-current (when (= :r-home (:page @router/route)) "page")} "Your Projects"])
        [link {:href "/account/password" :class "btn quiet small"} "Password"]
        [:button.btn.small {:disabled pending
                            :on-click (fn []
                                        (set-pending true)
                                        (p/let [{:keys [body]} (api/send! :post "/api/sign-out")]
                                          (set-pending false)
                                          (api/follow! body)))}
         "Sign out"]])]))

(defn field
  "A labelled form control with an optional hint that's linked by aria-describedby, not part
  of the label. `control` is hiccup like [:input {...}]."
  [{:keys [label hint class] :or {class "field"}} control]
  (let [id (react/useId)
        hint-id (str id "-hint")
        [tag & more] control
        [props children] (if (map? (first more)) [(first more) (rest more)] [{} more])]
    [:div {:class class}
     [:label {:html-for id} label]
     (into [tag (cond-> (assoc props :id id) hint (assoc :aria-describedby hint-id))] children)
     (when hint [:small {:id hint-id} hint])]))

(defn error-text [error] (when error [:p.error {:role "alert"} error]))

(defn page
  "A page with the top bar. :narrow for forms."
  [{:keys [narrow]} & children]
  [:<>
   [top-bar]
   (into [:main {:class (if narrow "page narrow" "page")}] children)])

(defn laptop-only
  "Interviewees fill in their Gram on a laptop or desktop only."
  [& children]
  [:<>
   [:div.laptop-block.page.narrow {:style {:padding-top 24}}
    [:div.card
     [:h2 "Please use a laptop or desktop"]
     [:p "Emogram needs a bigger screen so you have room to place and read your Stickies. Open this page on a laptop or desktop computer to carry on."]]]
   (into [:div.laptop-only] children)])

(defn small-screen-note []
  [:p.small-screen-note.notice.warn
   "You're on a small screen. You can look around, but the Overlay and Grams are easier to read on a laptop."])

(defn loading [] [:p.muted {:role "status"} "Loading…"])

(defn not-found-card []
  [:div.card
   [:h1 "Not found"]
   [:p "That page doesn't exist, or isn't yours to see."]
   [:div.row [link {:href "/" :class "btn"} "Go home"]]])

(defn load-error [{:keys [error status]}]
  (if (= 404 status)
    [not-found-card]
    [:div.card [:p.error {:role "alert"} error]]))

(defn copy-field [{:keys [value label]}]
  (let [[copied set-copied] (react/useState false)]
    [:div.row {:style {:flex-wrap "nowrap"}}
     [:input.input.mono.small {:read-only true :value value :aria-label label :on-focus #(.select (.-currentTarget %))}]
     [:button.btn {:type "button"
                   :on-click (fn []
                               (-> (.writeText js/navigator.clipboard value)
                                   (.then (fn [] (set-copied true) (js/setTimeout #(set-copied false) 2000)))
                                   ;; The field stays selectable.
                                   (.catch (fn [_]))))}
      (if copied "Copied" "Copy")]]))

(defn format-date
  "Like 29 Nov 2026."
  [d]
  (when d (.toLocaleDateString (js/Date. d) "en-GB" #js {:day "numeric" :month "short" :year "numeric"})))

(defn format-when
  "Like 29 Nov, 14:05."
  [d]
  (if d (.toLocaleString (js/Date. d) "en-GB" #js {:day "numeric" :month "short" :hour "2-digit" :minute "2-digit"}) "—"))

(defn today [] (format-date (js/Date.)))

;; ---------- Automatic deletion ----------

(defn use-hourly-tick
  "Re-renders the component every hour, so a day count stays right on a page left open."
  []
  (let [[_ set-tick] (react/useState 0)]
    (react/useEffect (fn [] (let [t (js/setInterval #(set-tick inc) 3600000)] #(js/clearInterval t))) #js [])))

(defn days-text [n] (case n 0 "today" 1 "1 day" (str n " days")))

(defn expiry
  "{:days :date :soon} for a Project's expires-at: whole days left (rounded up), the date, and
  whether it's 3 days or fewer away."
  [expires-at]
  (let [d (js/Date. expires-at)
        days (retention/days-left (.getTime d) (js/Date.now))]
    {:days days :date (format-date d) :soon (<= days 3)}))

(defn expiry-badge
  "\"Deleted in 23 days · 23 Dec 2026\" for a Project's expires-at. `subject` replaces
  \"Deleted\", e.g. \"Your Gram is deleted\"."
  [{:keys [expires-at subject] :or {subject "Deleted"}}]
  (use-hourly-tick)
  (let [{:keys [days date soon]} (expiry expires-at)]
    [:span {:class ["expiry" (when soon "soon")] :title (str "Deleted automatically on " date)}
     (str subject (if (zero? days) " today" (str " in " (days-text days)))) [:span.muted " · " date]]))

(defn form-values
  "The named fields of a submitted form, as a map of keywords to strings. Checkboxes are true when ticked."
  [^js form]
  (let [fd (js/FormData. form)]
    (into {} (for [^js el (array-seq (.-elements form))
                   :let [n (.-name el)]
                   :when (seq n)]
               [(keyword n) (if (= "checkbox" (.-type el)) (.-checked el) (or (.get fd n) ""))]))))
