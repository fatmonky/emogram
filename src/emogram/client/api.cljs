(ns emogram.client.api
  "Calls to Emogram's JSON API, and the signed-in user."
  (:require ["react" :as react]
            [emogram.client.router :as router]
            [emogram.json :as json]
            [promesa.core :as p]
            [reagent.core :as r]))

(defn request
  "A promise of {:status :ok :body} for a call to the API. Never rejects: a lost connection
  comes back as status 0."
  ([method path] (request method path nil))
  ([method path body]
   (-> (p/let [^js res (js/fetch path (clj->js (cond-> {:method (name method)
                                                        :credentials "same-origin"
                                                        :headers {"content-type" "application/json"}}
                                                 (not= method :get) (assoc :body (json/write (or body {}))))))
               text (.text res)]
         {:status (.-status res)
          :ok (.-ok res)
          :body (try (json/<-js (js/JSON.parse text)) (catch :default _ {}))})
       (p/catch (fn [_] {:status 0 :ok false :body {:error "Couldn't reach Emogram. Check your connection and try again."}})))))

;; ---------- The signed-in user ----------

(defonce session (r/atom {:loaded false :user nil :researcher-signup false}))

(defn refresh-user!
  "Loads who is signed in. A promise of the user, or nil."
  []
  (p/let [{:keys [body]} (request :get "/api/me")]
    (reset! session {:loaded true :user (:user body) :researcher-signup (true? (:researcher-signup body))})
    (:user body)))

(defn home-for
  "Where an account's home page is. An Interviewee's lists every Gram, never jumping to one."
  [{:keys [role]}]
  (if (= role "researcher") "/r" "/g?list=1"))

(defn follow!
  "After a call that answered with somewhere to go: refresh who is signed in, then go there."
  [{:keys [redirect]}]
  (p/do (refresh-user!) (router/navigate! redirect)))

(defn send!
  "Calls the API for a change. A promise of the response. When the answer says the person
  must sign in again (or similar), goes there."
  ([method path] (send! method path nil))
  ([method path body]
   (p/let [{:keys [status body] :as res} (request method path body)]
     (when (and (#{401 403} status) (:redirect body))
       (follow! body))
     res)))

;; ---------- Loading a page's data ----------

(defn use-load
  "Loads data for a page from the API: {:data :error :loading :reload}. Follows a redirect
  to sign in (or elsewhere) when the server answers with one. Loads again when `path`
  changes, or when the page is reloaded."
  [path]
  (let [[state set-state] (react/useState {:loading true})
        [tick set-tick] (react/useState 0)
        reloaded (:reloaded @router/route)]
    (react/useEffect
     (fn []
       (let [live (atom true)]
         (set-state #(assoc % :loading true))
         (p/let [{:keys [status ok body]} (request :get path)]
           (when @live
             (cond
               ok (set-state {:data body})
               (and (#{401 403} status) (:redirect body)) (follow! body)
               :else (set-state {:error (or (:error body) "Something went wrong.") :status status}))))
         #(reset! live false)))
     #js [path tick reloaded])
    (assoc state :reload #(set-tick inc) :set-data (fn [f] (set-state #(update % :data f))))))
