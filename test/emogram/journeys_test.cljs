(ns emogram.journeys-test
  (:require [cljs.test :refer [deftest is testing]]
            [emogram.gram.curve :refer [make-curve]]
            [emogram.gram.journeys :as j]))

(defn- pins [& uvs] (map (fn [[u v]] {:u u :v v}) (partition 2 uvs)))

(deftest shape-test
  (testing "lowest and highest points, trend, recovery"
    (let [s (j/shape (pins 0 0.2, 0.3 -0.7, 0.6 0, 1 0.5))]
      (is (= {:u 0.3 :v -0.7} (:low s)))
      (is (= {:u 1 :v 0.5} (:high s)))
      (is (< (abs (- 0.3 (:trend s))) 1e-9))
      (is (< (abs (- 1.2 (:recovery s))) 1e-9))
      (is (= 1 (:dips s)))
      (is (= "Dipped early, then recovered" (j/label s)))))
  (testing "pins in any order; ties go to the earlier moment"
    (let [s (j/shape (pins 0.8 -0.5, 0.2 -0.5, 0.5 0.4))]
      (is (= {:u 0.2 :v -0.5} (:low s)))))
  (testing "a dip needs a fall and a rise of at least 0.25"
    (is (= 0 (:dips (j/shape (pins 0 0, 0.5 -0.2, 1 0)))))
    (is (= 2 (:dips (j/shape (pins 0 0.5, 0.2 -0.5, 0.4 0.5, 0.6 -0.5, 0.8 0.5)))))
    (is (= "Up and down" (j/label (j/shape (pins 0 0.5, 0.2 -0.5, 0.4 0.5, 0.6 -0.5, 0.8 0.5))))))
  (testing "labels"
    (is (= "Fell, ending at their lowest" (j/label (j/shape (pins 0 0.5, 0.5 0.2, 1 -0.6)))))
    (is (= "Rose, ending at their highest" (j/label (j/shape (pins 0 -0.5, 0.5 0, 1 0.7)))))
    (is (= "Stayed fairly level" (j/label (j/shape (pins 0 0.1, 0.5 0, 1 0.1))))))
  (testing "needs two pins"
    (is (nil? (j/shape (pins 0.5 0.5))))))

(defn- person [id & uvs] {:id id :curve (make-curve (apply pins uvs))})

(def dippers [(person :a 0 0.3, 0.25 -0.7, 1 0.6) (person :b 0 0.2, 0.3 -0.8, 1 0.5) (person :c 0 0.4, 0.2 -0.6, 1 0.7)])
(def sliders [(person :d 0 0.6, 0.5 0.1, 1 -0.7) (person :e 0 0.7, 0.6 0.2, 1 -0.8)])

(deftest distance-test
  (let [dip-at (fn [u] (j/profile (make-curve (pins 0 0.5, u -0.5, 1 0.5))))]
    (is (zero? (j/distance (dip-at 0.3) (dip-at 0.3))))
    (is (< (j/distance (dip-at 0.3) (dip-at 0.4)) 0.1) "the same dip a little later is alike")
    (is (> (j/distance (dip-at 0.2) (dip-at 0.8)) 0.25) "a dip at the other end isn't")))

(deftest group-test
  (testing "two kinds of journey make two groups, largest first, people kept in order"
    (let [gs (j/group (concat sliders dippers) nil)]
      (is (= [[:a :b :c] [:d :e]] (mapv :ids gs)))
      (is (= j/samples (count (:mean (first gs)))))
      (is (= "Dipped early, then recovered" (j/label (:shape (first gs)))))
      (is (= "Fell, ending at their lowest" (j/label (:shape (second gs)))))))
  (testing "the Researcher can ask for a number of groups"
    (is (= 3 (count (j/group (concat dippers sliders) 3))))
    (is (= 1 (count (j/group (concat dippers sliders) 1))))
    (is (= 4 (count (j/group (concat dippers sliders) 9))) "at most one fewer than people"))
  (testing "everyone alike is one group"
    (is (= 1 (count (j/group [(person :a 0 0, 1 0.5) (person :b 0 0.05, 1 0.5) (person :c 0 0, 1 0.45)] nil)))))
  (testing "needs three people with a curve"
    (is (nil? (j/group (take 2 dippers) nil)))
    (is (nil? (j/group (conj (vec (take 2 dippers)) {:id :x :curve nil}) nil))))
  (testing "people who go up and down at slightly different times group together"
    (is (some #{[:t :u]} (map :ids (j/group (concat dippers sliders
                                                    [(person :t 0 0, 0.2 0.6, 0.4 -0.5, 0.6 0.6, 0.8 -0.4, 1 0.3)
                                                     (person :u 0 -0.1, 0.25 0.7, 0.5 -0.6, 0.75 0.5, 1 -0.2)])
                                            nil)))))
  (testing "same answer every time"
    (is (= (j/group (concat dippers sliders) nil) (j/group (concat dippers sliders) nil)))))
