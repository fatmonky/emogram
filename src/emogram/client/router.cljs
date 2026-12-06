(ns emogram.client.router
  "Addresses in the browser app. Every page has its own address, so links, reloads and the
  back button work as on any website."
  (:require [clojure.string :as str]
            [reagent.core :as r]))

(def routes
  [["/" :home]
   ["/sign-in" :sign-in]
   ["/sign-up" :sign-up]
   ["/account/password" :password]
   ["/invite/:token" :invite]
   ["/g" :g-home]
   ["/g/:project-id" :g-gram]
   ["/y/:year" :y-retrogram]
   ["/r" :r-home]
   ["/r/p/:project-id" :r-project]
   ["/r/p/:project-id/overlay" :r-overlay]
   ["/r/p/:project-id/gram/:gram-id" :r-gram]])

(defn match
  "{:page :params :query} for a path and query string."
  [path search]
  (let [segs (str/split path #"/" -1)
        query (into {} (for [[k v] (js/URLSearchParams. search)] [(keyword k) v]))]
    (or (some (fn [[pattern page]]
                (let [psegs (str/split pattern #"/" -1)]
                  (when (= (count psegs) (count segs))
                    (when-let [params (reduce (fn [acc [ps s]]
                                                (cond
                                                  (str/starts-with? ps ":") (assoc acc (keyword (subs ps 1)) (js/decodeURIComponent s))
                                                  (= ps s) acc
                                                  :else (reduced nil)))
                                              {} (map vector psegs segs))]
                      {:page page :params params :query query}))))
              routes)
        {:page :not-found :params {} :query query})))

(defn- current []
  (let [loc js/location
        path (let [p (.-pathname loc)] (if (and (> (count p) 1) (str/ends-with? p "/")) (subs p 0 (dec (count p))) p))]
    (assoc (match path (.-search loc)) :path path :search (.-search loc))))

(defonce route (r/atom nil))

(defn navigate!
  "Goes to an address in the app. :replace true replaces the history entry."
  ([href] (navigate! href {}))
  ([href {:keys [replace]}]
   (if replace
     (.replaceState js/history nil "" href)
     (.pushState js/history nil "" href))
   (reset! route (current))
   (js/scrollTo 0 0)))

(defn reload!
  "Shows the current page again, loading its data afresh."
  []
  (reset! route (assoc (current) :reloaded (js/Date.now))))

(defn start! []
  (reset! route (current))
  (.addEventListener js/window "popstate" #(reset! route (current))))

(defn link
  "An <a> that moves within the app without reloading the page."
  [{:keys [href] :as props} & children]
  (into [:a (assoc props :on-click (fn [^js e]
                                     (when (and (zero? (.-button e))
                                                (not (or (.-metaKey e) (.-ctrlKey e) (.-shiftKey e) (.-altKey e))))
                                       (.preventDefault e)
                                       (navigate! href))))]
        children))
