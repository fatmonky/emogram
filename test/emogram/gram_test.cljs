(ns emogram.gram-test
  (:require [cljs.test :refer [deftest is testing]]
            [emogram.gram.curve :refer [make-curve]]
            [emogram.gram.doc :as doc]
            [emogram.gram.regions :refer [area-title band compute-opposites compute-regions pins-near]]
            [emogram.gram.sticky-colors :as colors]))

(defn- close? [a b] (< (js/Math.abs (- a b)) 1e-6))

(deftest make-curve-test
  (testing "needs at least two pins"
    (is (nil? (make-curve [])))
    (is (nil? (make-curve [{:u 0.5 :v 0}]))))

  (testing "passes through every pin, whatever order they were added in"
    (let [pins [{:u 0.8 :v -0.6} {:u 0.1 :v 0.7} {:u 0.45 :v 0.2}]
          c (make-curve pins)]
      (doseq [p pins] (is (close? ((:f c) (:u p)) (:v p))))
      (is (= 0.1 (:u0 c)))
      (is (= 0.8 (:u1 c)))))

  (testing "never overshoots past the smiley or the unhappy face"
    (let [{:keys [f]} (make-curve [{:u 0 :v -1} {:u 0.1 :v 1} {:u 0.2 :v -1} {:u 0.9 :v 1} {:u 1 :v 1}])]
      (doseq [k (range 1001)
              :let [v (f (/ k 1000))]]
        (is (<= -1.000000001 v 1.000000001)))))

  (testing "copes with two pins at the same moment"
    (let [{:keys [f]} (make-curve [{:u 0.5 :v 0.5} {:u 0.5 :v -0.5}])]
      (is (js/isFinite (f 0.5))))))

(defn- curve [pins] (make-curve (map (fn [[u v]] {:u u :v v}) pins)))

;; Four people with the same dip-then-peak shape, one person who stays high.
(def ^:private shared [[0 0.6] [0.2 -0.6] [0.5 0.6] [1 0]])
(def ^:private curves
  [{:id "a" :curve (curve shared)}
   {:id "b" :curve (curve (map (fn [[u v]] [u (- v 0.05)]) shared))}
   {:id "c" :curve (curve (map (fn [[u v]] [u (+ v 0.05)]) shared))}
   {:id "d" :curve (curve (map (fn [[u v]] [u (* v 0.95)]) shared))}
   {:id "m" :curve (curve [[0 0.8] [1 0.9]])}])

(deftest compute-regions-test
  (let [regions (compute-regions curves {:threshold 4 :closeness 0.15})
        low (filter #(= -1 (:band %)) regions)]
    (testing "finds the shared trough and names it a low point"
      (is (seq low))
      (let [trough (first (filter #(and (<= (:u0 %) 0.2) (>= (:u1 %) 0.2)) low))]
        (is (= #{"a" "b" "c" "d"} (:ids trough)))))

    (testing "never joins cells from different bands into one area"
      (doseq [r regions]
        (is (= 1 (count (set (map (fn [[_ row]] (band (- 1 (/ (* (+ row 0.5) 2) 24)))) (:cells r))))))))

    (testing "pins-near keeps notes close to the area in time and height"
      (is (= [{:u 0.2 :v -0.6}]
             (pins-near (first low) [{:u 0.2 :v -0.6} {:u 0.2 :v 0.8} {:u 0.9 :v -0.6}])))))

  (testing "highlights nothing when too few curves agree"
    (is (= [] (compute-regions curves {:threshold 6 :closeness 0.15})))))

(deftest compute-opposites-test
  (let [happy {:id "h" :curve (curve [[0 0.8] [0.5 0.8] [1 0.1]])}
        sad {:id "s" :curve (curve [[0 -0.8] [0.5 -0.7] [1 0]])}
        flat {:id "f" :curve (curve [[0 0] [1 0]])}
        [area :as areas] (compute-opposites [happy sad flat] {})]
    (testing "marks the stretch where one person is happy while another is unhappy"
      (is (= 1 (count areas)))
      (is (= :apart (:kind area)))
      (is (= 0 (:u0 area)))
      (is (< 0.5 (:u1 area) 0.9))
      (is (< 1.5 (:gap area) 1.7))
      (is (= #{"h" "s" "f"} (:ids area)))
      (is (> ((:levels area) "h") 0.5 ((:levels area) "f") -0.5 ((:levels area) "s")))
      (is (= "Opposite feelings: 2 of 3 people" (area-title area 2 3))))

    (testing "covers the span from the lowest curve to the highest, in each column"
      (let [rows (set (map second (filter #(= 0 (first %)) (:cells area))))]
        (is (<= (apply min rows) 3))
        (is (>= (apply max rows) 20))))

    (testing "lists every Sticky in that stretch, high or low"
      (is (= [{:u 0.2 :v 0.8} {:u 0.3 :v -0.8}]
             (pins-near area [{:u 0.2 :v 0.8} {:u 0.3 :v -0.8} {:u 0.97 :v 0}])))))

  (testing "ignores mild opposites, a big gap when nobody is unhappy, and one person alone"
    (is (= [] (compute-opposites [{:id "x" :curve (curve [[0 0.45] [1 0.45]])} {:id "y" :curve (curve [[0 -0.45] [1 -0.45]])}] {})))
    (is (= [] (compute-opposites [{:id "x" :curve (curve [[0 1] [1 1]])} {:id "y" :curve (curve [[0 -0.2] [1 -0.2]])}] {})))
    (is (= [] (compute-opposites [{:id "x" :curve (curve [[0 1] [1 -1]])}] {}))))

  (testing "keeps only the stretches with the biggest gaps, in time order"
    ;; One steady happy person, another swinging up and down: four opposite stretches of different depth.
    (let [steady {:id "a" :curve (curve [[0 0.7] [1 0.7]])}
          swing {:id "b" :curve (curve [[0 0.5] [0.1 -1] [0.2 0.5] [0.35 -0.7] [0.5 0.5] [0.65 -0.9] [0.8 0.5] [0.9 -0.8] [1 0.5]])}
          all (compute-opposites [steady swing] {:top 10})
          top (compute-opposites [steady swing] {})]
      (is (= 4 (count all)))
      (is (= 3 (count top)))
      (is (= (sort-by :u0 (take 3 (sort-by #(- (:gap %)) all))) top))
      (is (apply < (map :u0 top)))
      (is (not-any? #(< 0.25 (:u0 %) 0.45) top) "the shallowest dip is left out"))))

(deftest sticky-colors-test
  (testing "stores yellow as no entry, so the default needs no data"
    (let [blue (colors/with-color {} "a" "blue")]
      (is (= {"a" "blue"} blue))
      (is (= {} (colors/with-color blue "a" "yellow")))))

  (testing "only accepts its own colours, and falls back to yellow"
    (is (colors/color? "pink"))
    (is (not (colors/color? "toString")))
    (is (not (colors/color? "#ff0000")))
    (is (= (colors/palette "yellow") (colors/palette "nonsense")))))

(def ^:private good-sticky {:id "s1" :u 0.3 :v 0.5 :text "Hi" :w 150 :h 88 :ox 12 :oy -100 :hidden false :z 1})

(deftest parse-doc-test
  (let [good {:start-label "When I joined" :stickies [good-sticky] :curve-on false :pins-only false}]
    (testing "accepts a well-formed Gram and drops unknown fields"
      (is (= good (doc/parse-doc (assoc-in good [:stickies 0 :extra] "x")))))
    (testing "rejects anything out of range or missing"
      (is (nil? (doc/parse-doc (assoc-in good [:stickies 0 :u] 1.5))))
      (is (nil? (doc/parse-doc (assoc-in good [:stickies 0 :z] 1.5))))
      (is (nil? (doc/parse-doc (assoc-in good [:stickies 0 :text] (apply str (repeat 4001 "a"))))))
      (is (nil? (doc/parse-doc (update good :stickies conj {:id "x"}))))
      (is (nil? (doc/parse-doc (dissoc good :curve-on))))
      (is (nil? (doc/parse-doc (assoc good :stickies (vec (repeat 151 good-sticky))))))
      (is (nil? (doc/parse-doc (assoc good :start-label 7)))))))
