(ns emogram.gram.retrogram
  "A Retrogram: one person's own Gram for a calendar year, with no Project around it. Its
  left edge is 1 January and its right edge 31 December, so u is the share of the year gone
  by. Shared by the server (which checks the year) and the browser app (which draws months).")

(def month-names ["Jan" "Feb" "Mar" "Apr" "May" "Jun" "Jul" "Aug" "Sep" "Oct" "Nov" "Dec"])

(def years-back
  "How many years before this one a Retrogram can be made for."
  4)

(defn leap? [year]
  (and (zero? (mod year 4)) (or (pos? (mod year 100)) (zero? (mod year 400)))))

(defn- month-days [year]
  [31 (if (leap? year) 29 28) 31 30 31 30 31 31 30 31 30 31])

(defn month-ticks
  "Each month of `year` as {:label :u0 :u1}: its short name, and where it starts and ends
  (0 is 1 Jan, 1 is the end of 31 Dec)."
  [year]
  (let [days (month-days year)
        total (reduce + days)
        starts (reductions + 0 days)]
    (mapv (fn [label a b] {:label label :u0 (/ a total) :u1 (/ b total)})
          month-names starts (rest starts))))

(defn years
  "The years a Retrogram can be made for, newest first: this year and `years-back` before it."
  [this-year]
  (vec (range this-year (- this-year years-back 1) -1)))

(defn year-ok?
  "Whether a Retrogram can be made for `year`. Allows next year too, since the person's
  clock may already be in the new year when the server's isn't."
  [year this-year]
  (and (int? year) (<= (- this-year years-back) year (inc this-year))))

(defn default-year
  "The year most people mean in month `month` (1 to 12): last year in January and February,
  this year from March on."
  [this-year month]
  (if (<= month 2) (dec this-year) this-year))

(defn prompt
  "What the Retrogram asks, in place of a Project's Primer."
  [year]
  (str "Think back over " year ", from January to December. Add a Sticky for each moment that stood out, "
       "at work, home or anywhere else; move the Sticky's pin as high or low as it felt for you. "
       "Only you can see your Retrogram."))
