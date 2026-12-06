(ns emogram.client.core
  "The browser app: picks the page for the address, after checking who is signed in."
  (:require [emogram.client.api :as api]
            [emogram.client.pages.account :as account]
            [emogram.client.pages.grams :as grams]
            [emogram.client.pages.home :as home]
            [emogram.client.pages.researcher :as researcher]
            [emogram.client.pages.retrogram :as retrogram]
            [emogram.client.router :as router]
            [emogram.client.ui :as ui]
            [reagent.core :as r]
            [reagent.dom.client :as rdomc]))

;; Every component is a React function component, so any of them can use hooks.
(r/set-default-compiler! (r/create-compiler {:function-components true}))

(def ^:private pages
  ;; page -> [component role]; role nil means anyone, :any means any signed-in user.
  {:home [home/home-page nil]
   :sign-in [account/sign-in-page nil]
   :sign-up [account/sign-up-page nil]
   :password [account/password-page nil]
   :invite [account/invite-page nil]
   :g-home [grams/g-home-page "interviewee"]
   :g-gram [grams/g-gram-page "interviewee"]
   :y-retrogram [retrogram/retro-page :any]
   :r-home [researcher/home-page "researcher"]
   :r-project [researcher/project-page "researcher"]
   :r-overlay [grams/r-overlay-page "researcher"]
   :r-gram [grams/r-gram-page "researcher"]})

(defn- where-instead
  "Where to send someone who can't see a page for `role`, or nil if they can."
  [role user]
  (when role
    (cond
      (nil? user) "/sign-in"
      (:must-change-password user) "/account/password"
      (and (not= :any role) (not= role (:role user))) "/")))

(defn- not-found-page []
  (ui/use-title "Not found")
  [ui/page {:narrow true} [ui/not-found-card]])

(defn- app []
  (let [{:keys [page params query path search]} @router/route
        {:keys [loaded user]} @api/session
        [component role] (get pages page [not-found-page nil])
        instead (when loaded (where-instead role user))]
    (ui/use-redirect instead)
    (cond
      (or (not loaded) instead) [:<> [ui/top-bar] [:main.page [ui/loading]]]
      ;; A new address starts its page afresh.
      :else ^{:key (str path search)} [component (assoc params :query query)])))

(defonce ^:private root (atom nil))

(defn- render! []
  (rdomc/render (or @root (reset! root (rdomc/create-root (.getElementById js/document "app")))) [app]))

(defn reload! [] (render!))

(defn init []
  (router/start!)
  (api/refresh-user!)
  (render!))
