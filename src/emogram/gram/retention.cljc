(ns emogram.gram.retention
  "How long a Project's data is kept: everything in a Project is deleted `days` after it was
  created or last renewed by its Researcher. Shared by the server (which deletes) and the
  browser app (which counts down).")

(def days 30)

(def ^:private day-ms (* 24 60 60 1000))

(defn days-left
  "Whole days until `expires-ms`, rounded up, from `now-ms`: 30 just after a renewal, 1 on the
  last day, 0 once it has expired."
  [expires-ms now-ms]
  (let [left (- expires-ms now-ms)]
    (if (pos? left) (long (Math/ceil (/ left day-ms))) 0)))
